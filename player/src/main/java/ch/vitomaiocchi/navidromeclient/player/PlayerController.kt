package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import java.util.IdentityHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * The player. It owns the queue, decides what plays and when, and holds the
 * state the ui watches; everything below it - the actual decoding, buffering and
 * output - is an [AudioEngine].
 *
 * Laziness is the point. A tracklist is handed over as a [LazyList] whose rows
 * nobody has read yet; the player reads exactly one row, the row about to play,
 * and only when it is about to play. Skipping reads one more. The tail of a ten
 * thousand row list is never touched, which is why the queue stores runs of rows
 * rather than rows, and never a materialized track.
 *
 * Construction is by hand: :app builds it with the real engine, tests build it
 * with a fake. See the secondary constructor.
 */
class PlayerController internal constructor(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
    engineFactory: (MediaControls) -> AudioEngine,
    /**
     * How many times a failed load is retried before the player gives up and holds
     * the track paused. Bounded so a permanently unreachable url does not spin.
     */
    private val maxLoadRetries: Int = DEFAULT_MAX_LOAD_RETRIES,
    /** How long to wait before retry number `n` (1-based). Backs off by default. */
    private val retryDelay: (Int) -> Duration = { attempt ->
        DEFAULT_RETRY_BASE * (1 shl (attempt - 1).coerceIn(0, MAX_RETRY_SHIFT))
    },
) : Player, MediaControls {

    /** The real thing: an ExoPlayer in this context's process. */
    constructor(context: Context, library: MediaLibrary, scope: CoroutineScope) : this(
        library,
        scope,
        { controls -> Media3AudioEngine(context.applicationContext, controls) },
    )

    private val engine: AudioEngine = engineFactory(this)
    private val scrobbler = Scrobbler(library, scope)
    private val queueCore = QueueCore()

    /**
     * Rows already read, so a track that has played before is not fetched again
     * when [previous] walks back to it. Identity-keyed: rows are told apart by
     * identity, as the ui tells them apart.
     */
    private val resolved = IdentityHashMap<Entry<Track>, Track>()

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _current = MutableStateFlow<Track?>(null)
    private val _position = MutableStateFlow(Duration.ZERO)
    private val _duration = MutableStateFlow(Duration.ZERO)
    private val _queue = MutableStateFlow(queueCore.snapshot())

    private var playWhenReady = false

    /**
     * Bumped by every command that changes what should be playing. A resolve
     * that finishes after a newer command is stale and is dropped, so a slow
     * fetch cannot resurrect the track the user already skipped past.
     */
    private var generation = 0

    private var ticker: Job? = null

    /** The request the current track is (or should be) playing, for a retry/reload. */
    private var lastRequest: AudioRequest? = null

    /** The pending automatic retry, if any. Cancelled by any newer command. */
    private var retryJob: Job? = null

    /** How many retries of the current track have already been spent. */
    private var retryAttempt = 0

    /** True when the current track failed to load and needs a reload before playing. */
    private var needsReload = false

    override val state: Flow<PlayerState> = _state.asStateFlow()
    override val currentTrack: Flow<Track?> = _current.asStateFlow()
    override val position: Flow<Duration> = _position.asStateFlow()
    override val duration: Flow<Duration> = _duration.asStateFlow()
    override val queue: Flow<Queue> = _queue.asStateFlow()

    init {
        scope.launch { engine.events.collect(::onEngineEvent) }
        // One poller for the life of the player: the engine's clock only has to
        // be watched while something is playing.
        ticker = scope.launch {
            while (true) {
                delay(POSITION_POLL_MS)
                if (playWhenReady) refreshPosition()
            }
        }
    }

    override fun play(trackList: TrackList, index: Int) {
        val gen = ++generation
        scope.launch {
            val items = library.getTracks(trackList).first()
            if (gen != generation || items.size == 0) return@launch

            // The user's own queue outlives the tracklist it was built on.
            val picked = queueCore.start(items, index) ?: return@launch
            queueCore.setTrackList(trackList)
            emitQueue()
            resolveAndStart(picked, 0, gen)
        }
    }

    override fun play() {
        if (!queueCore.hasCurrent) {
            val head = queueCore.playHead() ?: return
            val gen = ++generation
            emitQueue()
            resolveAndStart(head, 0, gen)
            return
        }
        // A load that died has nothing loaded to resume, so "play" means reload
        // and carry on from where it stopped rather than a silent no-op. A track
        // the library could not resolve at all has nothing to reload: it stays
        // held, and the user skips past it.
        if (needsReload && lastRequest == null) return
        playWhenReady = true
        if (needsReload) {
            restartCurrent()
            return
        }
        _state.value = PlayerState.PLAYING
        engine.play()
    }

    override fun pause() {
        if (!queueCore.hasCurrent) return
        playWhenReady = false
        engine.pause()
        _state.value = PlayerState.PAUSED
    }

    override fun next() {
        if (!queueCore.hasCurrent) {
            play()
            return
        }
        val nextItem = queueCore.advance()
        if (nextItem == null) {
            stop()
            return
        }
        val gen = ++generation
        emitQueue()
        resolveAndStart(nextItem, 0, gen)
    }

    override fun previous() {
        generation++
        when (val back = queueCore.back()) {
            // The track is already in hand, so there is nothing to read.
            is Back.Move -> {
                emitQueue()
                beginTrack(back.track, 0)
            }
            // The first track of the tracklist: there is nowhere to go, so play
            // it again from the top.
            Back.Restart -> {
                retryAttempt = 0
                val request = lastRequest
                if (needsReload && request != null) {
                    // It failed and has nothing loaded, so seeking would be a
                    // no-op: load it again instead.
                    needsReload = false
                    _position.value = Duration.ZERO
                    engine.load(request)
                    if (playWhenReady) engine.play()
                } else {
                    needsReload = false
                    engine.seekTo(0)
                    _position.value = Duration.ZERO
                }
            }
            Back.None -> Unit
        }
    }

    override fun seekTo(position: Duration) {
        if (!queueCore.hasCurrent) return
        val clamped = position.coerceIn(Duration.ZERO, _duration.value)
        engine.seekTo(clamped.inWholeMilliseconds)
        _position.value = clamped
    }

    // The media controls (notification / lock screen / Bluetooth) route here, so
    // they move the queue above rather than the engine's one-item playlist.
    override fun onPlay() {
        play()
    }

    override fun onPause() {
        pause()
    }

    override fun onSeekTo(positionMs: Long) {
        seekTo(positionMs.milliseconds)
    }

    override fun onSeekToNext() {
        next()
    }

    override fun onSeekToPrevious() {
        previous()
    }

    override fun queueAdd(track: Track) {
        // The track is in hand, so the row it becomes never has to be read.
        queueCore.add(track)
        emitQueue()
    }

    override fun queueMove(from: Int, to: Int) {
        queueCore.move(from, to)
        emitQueue()
    }

    override fun queueRemove(index: Int) {
        queueCore.remove(index)
        emitQueue()
    }

    /** Stops the engine and the poller. Called once, from the process owner. */
    fun release() {
        ticker?.cancel()
        ticker = null
        retryJob?.cancel()
        retryJob = null
        playWhenReady = false
        engine.release()
    }

    /** Reads the row and, if it is still the one that should play, starts it. */
    private fun resolveAndStart(item: Entry<Track>, positionMs: Long, gen: Int) {
        scope.launch {
            val track = resolve(item) ?: return@launch
            if (gen != generation) return@launch
            beginTrack(track, positionMs)
        }
    }

    private suspend fun resolve(item: Entry<Track>): Track? {
        resolved[item]?.let { return it }
        // A row something already read comes straight from peek; only a row that
        // is still unknown is worth a flow.
        val track = item.peek() ?: item.observe().firstOrNull { it != null } ?: return null
        resolved[item] = track
        return track
    }

    private fun beginTrack(track: Track, positionMs: Long) {
        playWhenReady = true
        queueCore.setCurrent(track)
        _current.value = track
        _duration.value = track.duration
        _position.value = positionMs.milliseconds
        _state.value = PlayerState.BUFFERING
        emitQueue()

        // A new track starts with a fresh retry budget.
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0

        val request = requestFor(track)
        if (request == null) {
            // The library could not resolve a source for this row: hold so the
            // user can move on, rather than tear the queue down over one bad row.
            lastRequest = null
            needsReload = false
            _state.value = PlayerState.PAUSED
            return
        }
        lastRequest = request
        needsReload = false
        loadCurrent(request, positionMs)
        scrobbler.onTrack(track)
    }

    /** Turns a track into something the engine can load, or null if it cannot. */
    private fun requestFor(track: Track): AudioRequest? =
        when (val source = library.audioSource(track)) {
            is AudioSource.Network -> AudioRequest(
                mediaId = track.id,
                uri = source.url,
                title = track.title,
                artist = track.artist,
                durationMs = track.duration.inWholeMilliseconds,
                headers = source.headers,
            )

            is AudioSource.File -> AudioRequest(
                mediaId = track.id,
                uri = source.path,
                title = track.title,
                artist = track.artist,
                durationMs = track.duration.inWholeMilliseconds,
            )

            // Nothing to point the engine at.
            AudioSource.Failed -> null
        }

    /** Loads a request and, if asked, resumes at [positionMs] before playing. */
    private fun loadCurrent(request: AudioRequest, positionMs: Long) {
        _position.value = positionMs.milliseconds
        engine.load(request)
        if (positionMs > 0) engine.seekTo(positionMs)
        engine.play()
    }

    /** Reloads the current track from scratch, resuming where it stopped. */
    private fun restartCurrent() {
        val request = lastRequest ?: return
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        needsReload = false
        loadCurrent(request, _position.value.inWholeMilliseconds)
    }

    /**
     * A load failed while the user wanted it playing: reload it after a backoff,
     * up to [maxLoadRetries] times. This is what turns a one-second drop on a
     * train into a brief silence instead of a dead player.
     */
    private fun scheduleRetry() {
        val request = lastRequest ?: return
        if (retryAttempt >= maxLoadRetries) return
        retryAttempt++
        val wait = retryDelay(retryAttempt)
        // Remember where it died: the reload must not start the track over.
        val positionMs = _position.value.inWholeMilliseconds
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(wait)
            // A pause, a skip or a stop in the meantime wins: only a track that is
            // still the one wanted gets reloaded.
            if (!playWhenReady || !queueCore.hasCurrent || lastRequest !== request) return@launch
            needsReload = false
            loadCurrent(request, positionMs)
        }
    }

    private fun onEngineEvent(event: AudioEngineEvent) {
        when (event) {
            AudioEngineEvent.Buffering ->
                if (queueCore.hasCurrent) _state.value = PlayerState.BUFFERING

            AudioEngineEvent.Ready -> {
                if (!queueCore.hasCurrent) return
                // It played, so the connection is back: a later drop gets a fresh
                // budget rather than inheriting this track's spent retries.
                retryAttempt = 0
                needsReload = false
                _state.value = if (playWhenReady) PlayerState.PLAYING else PlayerState.PAUSED
                refreshPosition()
            }

            // The track ran out on its own: move on as if the user had skipped.
            AudioEngineEvent.Ended -> next()

            is AudioEngineEvent.Failed -> {
                if (!queueCore.hasCurrent) return
                // The engine has nothing loaded any more, so it cannot be resumed
                // where it stopped; a reload is needed before it can play again.
                needsReload = true
                _state.value = PlayerState.PAUSED
                if (playWhenReady) scheduleRetry()
            }
        }
    }

    private fun refreshPosition() {
        if (!queueCore.hasCurrent) return
        val positionMs = engine.positionMs.coerceAtLeast(0)
        _position.value = positionMs.milliseconds
        val durationMs = engine.durationMs
        if (durationMs > 0) _duration.value = durationMs.milliseconds
        scrobbler.onPosition(positionMs)
    }

    private fun stop() {
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        needsReload = false
        lastRequest = null
        playWhenReady = false
        engine.pause()
        queueCore.clear()
        _current.value = null
        _duration.value = Duration.ZERO
        _position.value = Duration.ZERO
        _state.value = PlayerState.STOPPED
        scrobbler.reset()
        emitQueue()
    }

    private fun emitQueue() {
        _queue.value = queueCore.snapshot()
    }

    private companion object {
        const val POSITION_POLL_MS = 250L

        /** Retries of one failed load before the player gives up and waits. */
        const val DEFAULT_MAX_LOAD_RETRIES = 3

        /** Ceiling on the exponential backoff: retryN = base * 2^(N-1). */
        const val MAX_RETRY_SHIFT = 5

        val DEFAULT_RETRY_BASE = 1.seconds
    }
}
