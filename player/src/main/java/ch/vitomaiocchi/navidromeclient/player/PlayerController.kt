/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Player implementation. It owns the queue and player state, drives an AudioEngine and retries failed loads.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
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

class PlayerController internal constructor(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
    engineFactory: (MediaControls) -> AudioEngine,
    private val maxLoadRetries: Int = DEFAULT_MAX_LOAD_RETRIES,
    private val retryDelay: (Int) -> Duration = { attempt ->
        DEFAULT_RETRY_BASE * (1 shl (attempt - 1).coerceIn(0, MAX_RETRY_SHIFT))
    },
) : Player, MediaControls {

    constructor(context: Context, library: MediaLibrary, scope: CoroutineScope) : this(
        library,
        scope,
        { controls -> Media3AudioEngine(context.applicationContext, controls) },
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

    private var generation = 0

    private var ticker: Job? = null

    private var lastRequest: AudioRequest? = null

    private var retryJob: Job? = null

    private var retryAttempt = 0

    private var needsReload = false

    override val state: Flow<PlayerState> = _state.asStateFlow()
    override val currentTrack: Flow<Track?> = _current.asStateFlow()
    override val position: Flow<Duration> = _position.asStateFlow()
    override val duration: Flow<Duration> = _duration.asStateFlow()
    override val queue: Flow<Queue> = _queue.asStateFlow()

    init {
        scope.launch { engine.events.collect(::onEngineEvent) }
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
            val items = library.getList(trackList).first()
            if (gen != generation || items.size == 0) return@launch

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
            is Back.Move -> {
                emitQueue()
                beginTrack(back.track, 0)
            }
            Back.Restart -> {
                retryAttempt = 0
                val request = lastRequest
                if (needsReload && request != null) {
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

    fun release() {
        ticker?.cancel()
        ticker = null
        retryJob?.cancel()
        retryJob = null
        playWhenReady = false
        engine.release()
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

        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0

        val request = requestFor(track)
        if (request == null) {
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

            AudioSource.Failed -> null
        }

    private fun loadCurrent(request: AudioRequest, positionMs: Long) {
        _position.value = positionMs.milliseconds
        engine.load(request)
        if (positionMs > 0) engine.seekTo(positionMs)
        engine.play()
    }

    private fun restartCurrent() {
        val request = lastRequest ?: return
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        needsReload = false
        loadCurrent(request, _position.value.inWholeMilliseconds)
    }

    private fun scheduleRetry() {
        val request = lastRequest ?: return
        if (retryAttempt >= maxLoadRetries) return
        retryAttempt++
        val wait = retryDelay(retryAttempt)
        val positionMs = _position.value.inWholeMilliseconds
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(wait)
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
                retryAttempt = 0
                needsReload = false
                _state.value = if (playWhenReady) PlayerState.PLAYING else PlayerState.PAUSED
                refreshPosition()
            }

            AudioEngineEvent.Ended -> next()

            is AudioEngineEvent.Failed -> {
                if (!queueCore.hasCurrent) return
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

        const val DEFAULT_MAX_LOAD_RETRIES = 3

        const val MAX_RETRY_SHIFT = 5

        val DEFAULT_RETRY_BASE = 1.seconds
    }
}
