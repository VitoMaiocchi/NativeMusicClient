/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The playback brain: it follows the queue as the source of truth, drives the audio engine, keeps the state machine, gates offline playback, retries unstable streams, scrobbles and restores the last position.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.util.Log
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.audio.AudioEngine
import ch.vitomaiocchi.navidromeclient.player.audio.AudioRequest
import ch.vitomaiocchi.navidromeclient.player.audio.EngineEvent
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import java.util.LinkedHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

open class PlaybackController(
    private val library: MediaLibrary,
    private val engine: AudioEngine,
    private val playerQueue: PlayerQueue,
    private val store: PlayerStore,
    scope: CoroutineScope,
    private val maxLoadRetries: Int = DEFAULT_MAX_LOAD_RETRIES,
    private val retryDelay: (Int) -> Duration = { attempt ->
        DEFAULT_RETRY_BASE * (1 shl (attempt - 1).coerceIn(0, MAX_RETRY_SHIFT))
    },
    private val persistDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val resolveDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : Player {

    private val playerJob = SupervisorJob(scope.coroutineContext[Job])

    private val playerScope = CoroutineScope(
        scope.coroutineContext + playerJob + CoroutineExceptionHandler { _, error ->
            Log.w(TAG, "player task failed", error)
        },
    )

    private val scrobbler = Scrobbler(library, playerScope)

    private val requests = object : LinkedHashMap<String, AudioRequest>(REQUEST_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AudioRequest>) =
            size > REQUEST_CACHE_SIZE
    }

    private val stateWrites = Channel<PersistedPlayback>(Channel.CONFLATED)

    private val persistScope = CoroutineScope(scope.coroutineContext + persistDispatcher + SupervisorJob())

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _position = MutableStateFlow(Duration.ZERO)

    private var currentId: String? = null

    private var playWhenReady = false

    private var offline = false

    private var heldForOffline = false

    private var pendingAdvance = false

    private var advanceRequested = false

    private var advanceBase = 0

    private var needsReload = true

    private var generation = 0

    private var retryAttempt = 0

    private var lastRequest: AudioRequest? = null

    private var prefetchJob: Job? = null

    private var prefetchId: String? = null

    private var bufferingJob: Job? = null

    private var retryJob: Job? = null

    private var startJob: Job? = null

    private var lastSavedPlayback: PersistedPlayback? = null

    private var ticksSincePersist = 0

    private var pendingRestore: PersistedPlayback? = null

    private var userStarted = false

    override val state: Flow<PlayerState> = _state.asStateFlow()

    override val currentTrack: Flow<Track?> = playerQueue.queue
        .map { it.current }
        .distinctUntilChanged()
        .stateIn(playerScope, SharingStarted.Eagerly, playerQueue.queue.value.current)

    private val positionTicker: Flow<Duration> = flow {
        while (true) {
            emit(_position.value)
            _state.first { it == PlayerState.PLAYING }
            while (_state.value == PlayerState.PLAYING && playWhenReady && !heldForOffline) {
                refreshPosition()
                if (++ticksSincePersist >= PLAYBACK_SAVE_TICKS) persistState()
                emit(_position.value)
                delay(POSITION_POLL_MS)
            }
        }
    }.distinctUntilChanged()
        .shareIn(playerScope, SharingStarted.WhileSubscribed(POSITION_KEEP_ALIVE_MS), replay = 1)

    override val position: Flow<Duration> = positionTicker

    override val duration: Flow<Duration> = playerQueue.queue
        .map { it.current?.duration ?: Duration.ZERO }
        .distinctUntilChanged()
        .stateIn(playerScope, SharingStarted.Eagerly, Duration.ZERO)

    override val queue: Flow<Queue> = playerQueue.queue

    private val current: Track? get() = playerQueue.queue.value.current

    init {
        playerScope.launch { engine.events.collect { onEngineEvent(it) } }
        playerScope.launch { observeConnectivity() }
        playerScope.launch { playerQueue.queue.collect { onQueueChanged(it) } }
        persistScope.launch {
            for (playback in stateWrites) {
                try {
                    store.savePlayback(playback)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Unit
                }
            }
        }
        playerScope.launch { restorePlayback() }
    }

    override fun play(trackList: TrackList, index: Int) {
        userStarted = true
        pendingRestore = null
        playWhenReady = true
        heldForOffline = false
        pendingAdvance = false
        advanceRequested = false
        retryAttempt = 0
        retryJob?.cancel()
        retryJob = null
        generation++
        playerQueue.play(trackList, index, offline)
    }

    override fun play() {
        userStarted = true
        playWhenReady = true
        val snapshot = playerQueue.queue.value
        val track = snapshot.current
        if (track == null) {
            if (upcoming(snapshot) == 0) {
                playWhenReady = false
                return
            }
            pendingAdvance = true
            playerQueue.next(offline)
            return
        }
        if (offline && !playableOfflineNow(track)) {
            holdForOffline()
            return
        }
        heldForOffline = false
        pendingAdvance = false
        if (needsReload || lastRequest == null) {
            val gen = ++generation
            launchStart {
                if (gen != generation) return@launchStart
                beginPlayback(track, _position.value.inWholeMilliseconds, gen)
            }
            return
        }
        if (_state.value != PlayerState.BUFFERING) _state.value = PlayerState.PLAYING
        engine.play()
        persistState()
    }

    override fun pause() {
        userStarted = true
        generation++
        bufferingJob?.cancel()
        bufferingJob = null
        playWhenReady = false
        pendingAdvance = false
        heldForOffline = false
        advanceRequested = false
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        if (currentId == null) {
            if (_state.value == PlayerState.PLAYING || _state.value == PlayerState.BUFFERING) {
                _state.value = PlayerState.PAUSED
            }
            persistState()
            return
        }
        refreshPosition()
        engine.pause()
        _state.value = PlayerState.PAUSED
        persistState()
    }

    override fun next() {
        userStarted = true
        advance()
    }

    override fun previous() {
        userStarted = true
        if (currentId == null) return
        val before = playerQueue.queue.value.current?.id
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        playerQueue.previous(offline)
        val after = playerQueue.queue.value.current?.id
        if (after != before) {
            advanceRequested = false
            return
        }
        if (!offline) restartCurrent(0)
    }

    override fun seekTo(position: Duration) {
        if (currentId == null) return
        val duration = current?.duration ?: Duration.ZERO
        val clamped = if (duration > Duration.ZERO) {
            position.coerceIn(Duration.ZERO, duration)
        } else {
            position.coerceAtLeast(Duration.ZERO)
        }
        engine.seekTo(clamped.inWholeMilliseconds)
        _position.value = clamped
        if (!needsReload) persistState()
    }

    override fun queueAdd(track: Track) {
        playerQueue.add(track)
        prefetchNext()
    }

    override fun queueMove(from: Int, to: Int) {
        playerQueue.move(from, to)
        prefetchNext()
    }

    override fun queueRemove(index: Int) {
        playerQueue.remove(index)
        prefetchNext()
    }

    fun release() {
        generation++
        bufferingJob?.cancel()
        bufferingJob = null
        refreshPosition()
        persistState()
        playWhenReady = false
        prefetchJob?.cancel()
        prefetchJob = null
        retryJob?.cancel()
        retryJob = null
        startJob?.cancel()
        startJob = null
        engine.release()
        stateWrites.close()
        playerJob.cancel()
    }

    private fun advance() {
        bufferingJob?.cancel()
        bufferingJob = null
        val snapshot = playerQueue.queue.value
        val pending = upcoming(snapshot)
        if (snapshot.current == null && pending == 0) return
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        if (snapshot.current != null) engine.pause()
        if (pending == 0) {
            finish()
            return
        }
        if (playWhenReady) _state.value = PlayerState.PAUSED
        advanceRequested = true
        advanceBase = pending
        if (offline) pendingAdvance = true
        persistState()
        playerQueue.next(offline)
    }

    private fun onQueueChanged(snapshot: Queue) {
        val track = snapshot.current
        if (track == null) {
            if (currentId != null) stopPlayback()
            return
        }
        val advanced = advanceRequested && upcoming(snapshot) < advanceBase
        advanceRequested = false
        if (track.id == currentId && !advanced) return
        currentId = track.id
        pendingAdvance = false
        val gen = ++generation
        launchStart {
            if (gen != generation) return@launchStart
            startTrack(track, gen)
        }
    }

    private fun stopPlayback() {
        bufferingJob?.cancel()
        bufferingJob = null
        currentId = null
        _position.value = Duration.ZERO
        needsReload = true
        lastRequest = null
        playWhenReady = false
        heldForOffline = false
        pendingAdvance = false
        advanceRequested = false
        retryJob?.cancel()
        retryJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        startJob?.cancel()
        startJob = null
        scrobbler.reset()
        engine.pause()
        _state.value = PlayerState.STOPPED
        persistState()
    }

    private suspend fun startTrack(track: Track, gen: Int) {
        val restore = pendingRestore
        pendingRestore = null
        if (restore != null) {
            playWhenReady = restore.wasPlaying
            _position.value = clampToTrack(restore.position, track)
        } else {
            _position.value = Duration.ZERO
        }
        retryAttempt = 0
        heldForOffline = false
        needsReload = true
        scrobbler.onTrack(track)
        if (gen != generation) return
        if (offline && !playableOffline(track)) {
            holdForOffline()
            return
        }
        if (!playWhenReady) {
            _state.value = PlayerState.PAUSED
            lastRequest = null
            persistState()
            return
        }
        beginPlayback(track, _position.value.inWholeMilliseconds, gen)
    }

    private suspend fun beginPlayback(track: Track, positionMs: Long, gen: Int) {
        _state.value = PlayerState.BUFFERING
        val request = requestFor(track)
        if (gen != generation) return
        if (request == null) {
            lastRequest = null
            needsReload = true
            _state.value = PlayerState.PAUSED
            if (playWhenReady) scheduleRetry() else persistState()
            return
        }
        lastRequest = request
        needsReload = false
        loadCurrent(request, positionMs)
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
        persistState()
        prefetchNext()
    }

    private fun restartCurrent(positionMs: Long = _position.value.inWholeMilliseconds) {
        val track = playerQueue.queue.value.current ?: return
        if (offline && !playableOfflineNow(track)) {
            holdForOffline()
            return
        }
        val gen = ++generation
        _position.value = positionMs.milliseconds
        launchStart {
            if (gen != generation) return@launchStart
            beginPlayback(track, positionMs, gen)
        }
    }

    private suspend fun requestFor(track: Track): AudioRequest? {
        cachedRequest(track)?.let { return it }
        val source = try {
            withContext(resolveDispatcher) { library.audioSource(track) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AudioSource.Failed
        }
        val request = when (source) {
            is AudioSource.Network -> {
                if (source.url.isBlank()) {
                    null
                } else {
                    AudioRequest(
                        mediaId = track.id,
                        uri = source.url,
                        title = track.title,
                        artist = track.artist,
                        durationMs = track.duration.inWholeMilliseconds,
                        headers = source.headers,
                    )
                }
            }

            is AudioSource.File -> AudioRequest(
                mediaId = track.id,
                uri = source.path,
                title = track.title,
                artist = track.artist,
                durationMs = track.duration.inWholeMilliseconds,
                local = true,
            )

            AudioSource.Failed -> null
        }
        if (request != null) {
            synchronized(requests) { requests[track.id] = request }
        }
        return request
    }

    private fun cachedRequest(track: Track): AudioRequest? =
        synchronized(requests) { requests[track.id] }

    private fun forgetRequest(track: Track) {
        synchronized(requests) { requests.remove(track.id) }
    }

    private suspend fun playableOffline(track: Track): Boolean = track.offline || requestFor(track)?.local == true

    private fun playableOfflineNow(track: Track): Boolean = track.offline ||
        lastRequest?.takeIf { it.mediaId == track.id }?.local == true ||
        cachedRequest(track)?.local == true

    private fun prefetchNext() {
        if (!playWhenReady) return
        val snapshot = playerQueue.queue.value
        val next = when {
            snapshot.activeQueue.size > 0 -> snapshot.activeQueue[0]
            snapshot.passiveQueue.size > 0 -> snapshot.passiveQueue[0]
            else -> return
        }
        val track = next.peek() ?: return
        if (cachedRequest(track) != null) {
            prefetchId = track.id
            return
        }
        if (track.id == prefetchId && prefetchJob?.isActive == true) return
        prefetchId = track.id
        prefetchJob?.cancel()
        prefetchJob = playerScope.launch {
            val request = requestFor(track) ?: return@launch
            if (offline && !request.local) forgetRequest(track)
        }
    }

    private suspend fun scheduleRetry() {
        val track = playerQueue.queue.value.current ?: return
        if (offline && !playableOffline(track)) {
            holdForOffline()
            return
        }
        if (retryAttempt >= maxLoadRetries) {
            persistState()
            return
        }
        retryAttempt++
        val wait = retryDelay(retryAttempt)
        val positionMs = _position.value.inWholeMilliseconds
        val gen = generation
        retryJob?.cancel()
        retryJob = playerScope.launch {
            delay(wait)
            if (gen != generation) return@launch
            if (!playWhenReady || currentId != track.id) return@launch
            if (offline && !playableOffline(track)) {
                holdForOffline()
                return@launch
            }
            needsReload = false
            val request = requestFor(track)
            if (request == null) {
                lastRequest = null
                _state.value = PlayerState.PAUSED
                retryJob = null
                scheduleRetry()
                return@launch
            }
            lastRequest = request
            loadCurrent(request, positionMs)
        }
    }

    private fun holdForOffline() {
        if (currentId == null) return
        bufferingJob?.cancel()
        bufferingJob = null
        refreshPosition()
        heldForOffline = true
        needsReload = true
        lastRequest = null
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        engine.pause()
        _state.value = PlayerState.PAUSED
        persistState()
    }

    private suspend fun observeConnectivity() {
        while (true) {
            try {
                library.offline().collect { onConnectivityChanged(it) }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                delay(OFFLINE_RETRY_MS)
            }
        }
    }

    private fun onConnectivityChanged(nowOffline: Boolean) {
        val wasOffline = offline
        offline = nowOffline
        if (nowOffline) {
            val track = current
            if (track != null && !playableOfflineNow(track)) holdForOffline() else persistState()
            return
        }
        if (!wasOffline) return
        if (!playWhenReady) {
            heldForOffline = false
            persistState()
            return
        }
        if (pendingAdvance) {
            pendingAdvance = false
            heldForOffline = false
            retryAttempt = 0
            advance()
            return
        }
        if (heldForOffline) {
            heldForOffline = false
            if (currentId != null) restartCurrent()
        }
    }

    private fun onEngineEvent(event: EngineEvent) {
        when (event) {
            EngineEvent.Buffering -> {
                if (currentId == null) return
                if (heldForOffline || !playWhenReady) return
                if (_state.value == PlayerState.BUFFERING) return
                bufferingJob?.cancel()
                bufferingJob = playerScope.launch {
                    delay(BUFFERING_DEBOUNCE_MS)
                    if (currentId == null || heldForOffline || !playWhenReady) return@launch
                    if (_state.value == PlayerState.PLAYING) _state.value = PlayerState.BUFFERING
                }
            }

            EngineEvent.Ready -> {
                bufferingJob?.cancel()
                bufferingJob = null
                if (currentId == null) return
                if (playWhenReady) needsReload = false
                retryAttempt = 0
                val track = current
                _state.value = when {
                    offline && track != null && !playableOfflineNow(track) -> PlayerState.PAUSED
                    playWhenReady -> PlayerState.PLAYING
                    else -> PlayerState.PAUSED
                }
                if (_state.value == PlayerState.PLAYING) refreshPosition()
                persistState()
            }

            EngineEvent.Ended -> {
                if (!playWhenReady) {
                    needsReload = true
                    _state.value = PlayerState.PAUSED
                    persistState()
                    return
                }
                advance()
            }

            EngineEvent.Interrupted -> {
                bufferingJob?.cancel()
                bufferingJob = null
                if (currentId == null) return
                refreshPosition()
                playWhenReady = false
                heldForOffline = false
                pendingAdvance = false
                _state.value = PlayerState.PAUSED
                persistState()
            }

            EngineEvent.Resumed -> {
                if (currentId == null) return
                val track = current
                if (heldForOffline || (offline && track != null && !playableOfflineNow(track))) return
                playWhenReady = true
                needsReload = false
                _state.value = PlayerState.PLAYING
                refreshPosition()
                persistState()
            }

            is EngineEvent.Failed -> {
                if (currentId == null) return
                val track = current
                if (offline && track != null && !playableOfflineNow(track)) {
                    holdForOffline()
                    return
                }
                track?.let { forgetRequest(it) }
                needsReload = true
                _state.value = PlayerState.PAUSED
                if (playWhenReady) playerScope.launch { scheduleRetry() } else persistState()
            }
        }
    }

    private fun refreshPosition() {
        if (currentId == null) return
        val positionMs = engine.positionMs.coerceAtLeast(0)
        _position.value = positionMs.milliseconds
        scrobbler.onPosition(positionMs)
    }

    private suspend fun restorePlayback() {
        val playback = try {
            withTimeoutOrNull(RESTORE_TIMEOUT_MS) {
                withContext(persistDispatcher) { store.loadPlayback() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        if (userStarted) return
        pendingRestore = playback
        val track = playerQueue.queue.value.current ?: return
        if (track.id != currentId) {
            currentId = track.id
            val gen = ++generation
            launchStart {
                if (gen != generation) return@launchStart
                startTrack(track, gen)
            }
            return
        }
        pendingRestore = null
        applyRestored(playback, track)
    }

    private fun applyRestored(playback: PersistedPlayback, track: Track) {
        val position = clampToTrack(playback.position, track)
        _position.value = position
        playWhenReady = playback.wasPlaying
        if (!playback.wasPlaying) {
            needsReload = true
            if (_state.value != PlayerState.STOPPED) _state.value = PlayerState.PAUSED
            persistState()
            return
        }
        val gen = ++generation
        launchStart {
            if (gen != generation) return@launchStart
            if (offline && !playableOffline(track)) {
                holdForOffline()
                return@launchStart
            }
            beginPlayback(track, position.inWholeMilliseconds, gen)
        }
    }

    private fun finish() {
        generation++
        bufferingJob?.cancel()
        bufferingJob = null
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        needsReload = true
        lastRequest = null
        playWhenReady = false
        heldForOffline = false
        pendingAdvance = false
        advanceRequested = false
        engine.pause()
        engine.seekTo(0)
        _position.value = Duration.ZERO
        _state.value = if (currentId != null) PlayerState.PAUSED else PlayerState.STOPPED
        persistState()
    }

    private fun clampToTrack(position: Duration, track: Track): Duration {
        val duration = track.duration
        return if (duration > Duration.ZERO) {
            position.coerceIn(Duration.ZERO, duration)
        } else {
            position.coerceAtLeast(Duration.ZERO)
        }
    }

    private fun upcoming(snapshot: Queue): Int = snapshot.activeQueue.size + snapshot.passiveQueue.size

    private fun persistState() {
        ticksSincePersist = 0
        val snapshot = PersistedPlayback(_position.value, playWhenReady)
        if (snapshot == lastSavedPlayback) return
        lastSavedPlayback = snapshot
        stateWrites.trySend(snapshot)
    }

    private fun launchStart(block: suspend () -> Unit) {
        startJob?.cancel()
        startJob = playerScope.launch { block() }
    }

    private companion object {
        const val TAG = "PlaybackController"

        const val POSITION_POLL_MS = 250L

        const val BUFFERING_DEBOUNCE_MS = 400L

        const val POSITION_KEEP_ALIVE_MS = 5_000L

        const val PLAYBACK_SAVE_TICKS = 40

        const val OFFLINE_RETRY_MS = 30_000L

        const val REQUEST_CACHE_SIZE = 8

        const val DEFAULT_MAX_LOAD_RETRIES = Int.MAX_VALUE

        const val MAX_RETRY_SHIFT = 5

        const val RESTORE_TIMEOUT_MS = 5_000L

        val DEFAULT_RETRY_BASE = 1.seconds
    }
}
