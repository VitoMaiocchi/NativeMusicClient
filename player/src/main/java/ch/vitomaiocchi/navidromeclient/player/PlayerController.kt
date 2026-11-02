/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Player implementation. It owns the persistent queue and player state, drives an AudioEngine, respects offline availability and retries failed loads.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import android.graphics.Bitmap
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import java.io.ByteArrayOutputStream
import java.util.IdentityHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class PlayerController internal constructor(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
    engineFactory: (MediaControls) -> AudioEngine,
    private val maxLoadRetries: Int = DEFAULT_MAX_LOAD_RETRIES,
    private val retryDelay: (Int) -> Duration = { attempt ->
        DEFAULT_RETRY_BASE * (1 shl (attempt - 1).coerceIn(0, MAX_RETRY_SHIFT))
    },
    private val store: PlayerStore = PlayerStore.None,
) : Player, MediaControls {

    constructor(context: Context, library: MediaLibrary, scope: CoroutineScope) : this(
        library,
        scope,
        { controls -> Media3AudioEngine(context.applicationContext, controls) },
        store = SharedPreferencesPlayerStore(context.applicationContext),
    )

    private val engine: AudioEngine = engineFactory(this)
    private val scrobbler = Scrobbler(library, scope)
    private val queueCore = QueueCore()

    private val resolved = IdentityHashMap<Entry<Track>, Track>()

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _current = MutableStateFlow<Track?>(null)
    private val _position = MutableStateFlow(Duration.ZERO)
    private val _duration = MutableStateFlow(Duration.ZERO)
    private val _queue = MutableStateFlow(queueCore.snapshot())

    private var playWhenReady = false

    private var offline = false

    private var heldForOffline = false

    private var pendingPlay = false

    private var pendingAdvance = false

    private var generation = 0

    private var ticker: Job? = null

    private var lastRequest: AudioRequest? = null

    private var retryJob: Job? = null

    private var retryAttempt = 0

    private var needsReload = false

    private var lastPersistedAt = 0L

    override val state: Flow<PlayerState> = _state.asStateFlow()
    override val currentTrack: Flow<Track?> = _current.asStateFlow()
    override val position: Flow<Duration> = _position.asStateFlow()
    override val duration: Flow<Duration> = _duration.asStateFlow()
    override val queue: Flow<Queue> = _queue.asStateFlow()

    init {
        scope.launch { engine.events.collect(::onEngineEvent) }
        scope.launch {
            try {
                library.offline().collect(::onConnectivityChanged)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Unit
            }
        }
        scope.launch { restoreState() }
        ticker = scope.launch {
            while (true) {
                delay(POSITION_POLL_MS)
                if (playWhenReady && !heldForOffline && _state.value != PlayerState.PAUSED) {
                    refreshPosition()
                    persistPositionPeriodically()
                }
            }
        }
    }

    override fun play(trackList: TrackList, index: Int) {
        val gen = ++generation
        pendingAdvance = false
        scope.launch {
            val items = try {
                library.getList(trackList).first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            if (gen != generation || items.size == 0) return@launch

            if (offline) {
                val target = items[index.coerceIn(0, items.size - 1)]
                val track = resolve(target)
                if (gen != generation) return@launch
                if (track == null || !track.offline) {
                    stageOffline(trackList, items, index)
                    return@launch
                }
            }

            val picked = queueCore.start(items, index) ?: return@launch
            queueCore.setTrackList(trackList)
            playWhenReady = true
            pendingPlay = false
            heldForOffline = false
            publish()
            resolveAndStart(picked, 0, gen)
        }
    }

    override fun play() {
        if (!queueCore.hasCurrent) {
            val head = queueCore.peekHead() ?: return
            val gen = ++generation
            scope.launch {
                val track = resolve(head) ?: return@launch
                if (gen != generation) return@launch
                if (offline && !track.offline) {
                    playWhenReady = true
                    pendingPlay = true
                    heldForOffline = true
                    needsReload = true
                    _state.value = PlayerState.PAUSED
                    publish()
                    return@launch
                }
                queueCore.playHead()
                playWhenReady = true
                pendingPlay = false
                heldForOffline = false
                publish()
                beginTrack(track, 0)
            }
            return
        }

        val current = queueCore.current
        if (offline && current != null && !current.offline) {
            playWhenReady = true
            holdForOffline()
            return
        }

        playWhenReady = true
        pendingPlay = false
        heldForOffline = false
        if (needsReload || lastRequest == null) {
            restartCurrent()
            return
        }
        _state.value = PlayerState.PLAYING
        engine.play()
        persist()
    }

    override fun pause() {
        playWhenReady = false
        pendingPlay = false
        heldForOffline = false
        if (!queueCore.hasCurrent) {
            if (_state.value == PlayerState.PLAYING || _state.value == PlayerState.BUFFERING) {
                _state.value = PlayerState.PAUSED
            }
            persist()
            return
        }
        engine.pause()
        _state.value = PlayerState.PAUSED
        persist()
    }

    override fun next() = advance(auto = false)

    override fun previous() {
        generation++
        val current = queueCore.current ?: return
        val previous = queueCore.peekPrevious()
        if (previous != null && offline && !previous.offline) {
            persist()
            return
        }
        pendingAdvance = false
        when (val back = queueCore.back()) {
            is Back.Move -> {
                publish()
                beginTrack(back.track, 0)
            }
            Back.Restart -> {
                if (offline && !current.offline) {
                    persist()
                    return
                }
                retryAttempt = 0
                needsReload = true
                if (playWhenReady) {
                    restartCurrent(positionMs = 0)
                } else {
                    _position.value = Duration.ZERO
                    persist()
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
        persist()
    }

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
        queueCore.add(track)
        publish()
    }

    override fun queueMove(from: Int, to: Int) {
        queueCore.move(from, to)
        publish()
    }

    override fun queueRemove(index: Int) {
        queueCore.remove(index)
        publish()
    }

    fun release() {
        generation++
        persist()
        ticker?.cancel()
        ticker = null
        retryJob?.cancel()
        retryJob = null
        playWhenReady = false
        engine.release()
    }

    private fun advance(auto: Boolean) {
        if (!queueCore.hasCurrent) {
            play()
            return
        }
        val gen = ++generation
        scope.launch {
            val pending = queueCore.peekNext()
            if (pending == null) {
                stop()
                return@launch
            }
            val track = resolve(pending)
            if (gen != generation) return@launch
            if (track == null) {
                if (auto) {
                    pendingAdvance = true
                    _state.value = PlayerState.PAUSED
                    persist()
                }
                return@launch
            }
            if (offline && !track.offline) {
                if (auto) {
                    pendingAdvance = true
                    _state.value = PlayerState.PAUSED
                    persist()
                }
                return@launch
            }

            queueCore.advance() ?: run {
                stop()
                return@launch
            }
            pendingAdvance = false
            publish()
            beginTrack(track, 0)
        }
    }

    private fun stageOffline(trackList: TrackList, items: LazyList<Track>, index: Int) {
        engine.pause()
        queueCore.stage(items, index)
        queueCore.setTrackList(trackList)
        playWhenReady = true
        pendingPlay = true
        pendingAdvance = false
        heldForOffline = true
        needsReload = true
        lastRequest = null
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        _current.value = null
        _duration.value = Duration.ZERO
        _position.value = Duration.ZERO
        _state.value = PlayerState.PAUSED
        scrobbler.reset()
        publish()
    }

    private fun resolveAndStart(item: Entry<Track>, positionMs: Long, gen: Int) {
        scope.launch {
            val track = resolve(item) ?: return@launch
            if (gen != generation) return@launch
            beginTrack(track, positionMs)
        }
    }

    private suspend fun resolve(item: Entry<Track>): Track? {
        resolved[item]?.let { return it }
        val track = try {
            item.peek() ?: item.observe().firstOrNull { it != null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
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
        publish()
        scrobbler.onTrack(track)

        if (offline && !track.offline) {
            heldForOffline = true
            needsReload = true
            lastRequest = null
            retryJob?.cancel()
            retryJob = null
            retryAttempt = 0
            _state.value = PlayerState.PAUSED
            persist()
            return
        }

        heldForOffline = false
        pendingPlay = false
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0

        val request = requestFor(track)
        if (request == null) {
            lastRequest = null
            needsReload = true
            _state.value = PlayerState.PAUSED
            if (playWhenReady) scheduleRetry()
            persist()
            return
        }
        lastRequest = request
        needsReload = false
        loadCurrent(request, positionMs)
        loadArtwork(track)
    }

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
                isFile = true,
            )

            AudioSource.Failed -> null
        }

    private fun loadCurrent(request: AudioRequest, positionMs: Long) {
        _position.value = positionMs.milliseconds
        _state.value = PlayerState.BUFFERING
        engine.load(request)
        if (positionMs > 0) engine.seekTo(positionMs)
        if (playWhenReady) {
            engine.play()
        } else {
            engine.pause()
            _state.value = PlayerState.PAUSED
        }
        persist()
    }

    private fun restartCurrent(positionMs: Long = _position.value.inWholeMilliseconds) {
        val track = queueCore.current ?: return
        if (offline && !track.offline) {
            holdForOffline()
            return
        }
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        needsReload = false
        val request = requestFor(track)
        if (request == null) {
            lastRequest = null
            needsReload = true
            _state.value = PlayerState.PAUSED
            if (playWhenReady) scheduleRetry()
            persist()
            return
        }
        lastRequest = request
        loadCurrent(request, positionMs)
    }

    private fun scheduleRetry() {
        val track = queueCore.current ?: return
        if (offline && !track.offline) {
            holdForOffline()
            return
        }
        if (retryAttempt >= maxLoadRetries) return
        retryAttempt++
        val wait = retryDelay(retryAttempt)
        val positionMs = _position.value.inWholeMilliseconds
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(wait)
            if (!playWhenReady || queueCore.current?.id != track.id) return@launch
            if (offline && !track.offline) {
                heldForOffline = true
                _state.value = PlayerState.PAUSED
                persist()
                return@launch
            }
            needsReload = false
            val request = requestFor(track)
            if (request == null) {
                lastRequest = null
                _state.value = PlayerState.PAUSED
                persist()
                retryJob = null
                scheduleRetry()
                return@launch
            }
            lastRequest = request
            loadCurrent(request, positionMs)
        }
    }

    private fun holdForOffline() {
        if (!queueCore.hasCurrent) return
        heldForOffline = true
        needsReload = true
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        engine.pause()
        if (_state.value != PlayerState.STOPPED) _state.value = PlayerState.PAUSED
        persist()
    }

    private fun onConnectivityChanged(nowOffline: Boolean) {
        val wasOffline = offline
        offline = nowOffline

        if (nowOffline) {
            val track = queueCore.current
            if (track != null && !track.offline) {
                holdForOffline()
            } else {
                persist()
            }
            return
        }

        if (!wasOffline) return
        if (!playWhenReady) {
            heldForOffline = false
            persist()
            return
        }
        if (pendingAdvance) {
            pendingAdvance = false
            heldForOffline = false
            advance(auto = true)
            return
        }
        if (heldForOffline) {
            heldForOffline = false
            if (queueCore.hasCurrent) {
                restartCurrent()
            } else if (pendingPlay) {
                play()
            }
        }
    }

    private fun onEngineEvent(event: AudioEngineEvent) {
        when (event) {
            AudioEngineEvent.Buffering -> {
                if (!queueCore.hasCurrent) return
                if (heldForOffline) return
                _state.value = PlayerState.BUFFERING
            }

            AudioEngineEvent.Ready -> {
                if (!queueCore.hasCurrent) return
                if (playWhenReady) needsReload = false
                retryAttempt = 0
                val current = queueCore.current
                _state.value = when {
                    offline && current != null && !current.offline -> PlayerState.PAUSED
                    playWhenReady -> PlayerState.PLAYING
                    else -> PlayerState.PAUSED
                }
                if (_state.value == PlayerState.PLAYING) refreshPosition()
                persist()
            }

            AudioEngineEvent.Ended -> {
                if (!playWhenReady) {
                    needsReload = true
                    _state.value = PlayerState.PAUSED
                    persist()
                    return
                }
                advance(auto = true)
            }

            is AudioEngineEvent.Failed -> {
                if (!queueCore.hasCurrent) return
                val current = queueCore.current
                if (offline && current != null && !current.offline) {
                    holdForOffline()
                    return
                }
                needsReload = true
                _state.value = PlayerState.PAUSED
                if (playWhenReady) scheduleRetry() else persist()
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

    private fun loadArtwork(track: Track) {
        scope.launch {
            val artwork = artworkFor(track) ?: return@launch
            if (queueCore.current?.id != track.id) return@launch
            engine.updateArtwork(track.id, artwork)
        }
    }

    private suspend fun artworkFor(track: Track): ByteArray? =
        withTimeoutOrNull(ARTWORK_TIMEOUT_MS) {
            val result = library.coverArt(track, ARTWORK_SIZE).firstOrNull {
                it is CoverArt.Ready || it is CoverArt.Missing
            } as? CoverArt.Ready ?: return@withTimeoutOrNull null
            runCatching {
                ByteArrayOutputStream().use { output ->
                    result.bitmap.compress(Bitmap.CompressFormat.JPEG, ARTWORK_QUALITY, output)
                    output.toByteArray()
                }
            }.getOrNull()
        }

    private suspend fun restoreState() {
        val stored = try {
            store.load()
        } catch (e: Exception) {
            null
        } ?: return
        val gen = generation

        val source = stored.trackList
            ?.takeIf { it != TrackList.Empty }
            ?.let { list ->
                try {
                    library.getList(list).first()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        if (gen != generation) return

        queueCore.setTrackList(stored.trackList ?: TrackList.Empty)
        if (!queueCore.restore(stored.queue, source)) {
            publish(save = false)
            return
        }

        val current = stored.queue.current
        val snapshot = queueCore.snapshot()
        _current.value = current
        _duration.value = current?.duration ?: Duration.ZERO
        _position.value = stored.positionMs.coerceAtLeast(0).milliseconds
        playWhenReady = stored.playWhenReady
        heldForOffline = false
        needsReload = true
        lastRequest = null
        _state.value = when {
            current == null && snapshot.activeQueue.size + snapshot.passiveQueue.size == 0 ->
                PlayerState.STOPPED
            else -> PlayerState.PAUSED
        }
        scrobbler.reset()
        publish(save = false)

        if (current != null && stored.playWhenReady) {
            beginTrack(current, stored.positionMs)
        }
    }

    private fun stop() {
        generation++
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        needsReload = false
        lastRequest = null
        playWhenReady = false
        heldForOffline = false
        pendingPlay = false
        pendingAdvance = false
        engine.pause()
        queueCore.clear()
        _current.value = null
        _duration.value = Duration.ZERO
        _position.value = Duration.ZERO
        _state.value = PlayerState.STOPPED
        scrobbler.reset()
        publish()
    }

    private fun publish(save: Boolean = true) {
        _queue.value = queueCore.snapshot()
        if (save) persist()
    }

    private fun persist() {
        lastPersistedAt = System.currentTimeMillis()
        try {
            store.save(
                StoredPlayer(
                    trackList = queueCore.trackList(),
                    queue = queueCore.export(),
                    positionMs = _position.value.inWholeMilliseconds,
                    playWhenReady = playWhenReady,
                    state = _state.value,
                )
            )
        } catch (e: Exception) {
            Unit
        }
    }

    private fun persistPositionPeriodically() {
        val now = System.currentTimeMillis()
        if (now - lastPersistedAt >= POSITION_PERSIST_INTERVAL_MS) persist()
    }

    private companion object {
        const val POSITION_POLL_MS = 250L

        const val POSITION_PERSIST_INTERVAL_MS = 2_000L

        const val DEFAULT_MAX_LOAD_RETRIES = Int.MAX_VALUE

        const val MAX_RETRY_SHIFT = 5

        const val ARTWORK_TIMEOUT_MS = 3_000L

        const val ARTWORK_SIZE = 512

        const val ARTWORK_QUALITY = 90

        val DEFAULT_RETRY_BASE = 1.seconds
    }
}
