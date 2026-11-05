/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The playback brain. It owns the queue, drives the audio engine, keeps the state machine, gates offline playback, retries unstable streams, scrobbles and restores the last session.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import android.util.Log
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.player.interfaces.AudioEngine
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.AudioRequest
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.EngineEvent
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

open class PlaybackController(
    private val library: MediaLibrary,
    private val engine: AudioEngine,
    private val store: PlaybackStore,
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
    private val persistence = PlaybackPersistence(scope, persistDispatcher, store)
    private val scrobbler = Scrobbler(library, playerScope)
    private val queueCore = QueueCore()

    private val resolved = IdentityHashMap<Entry<Track>, Track>()

    private val resolvedLock = Any()

    private val requests = ConcurrentHashMap<String, AudioRequest>()

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _current = MutableStateFlow<Track?>(null)
    private val _position = MutableStateFlow(Duration.ZERO)
    private val _duration = MutableStateFlow(Duration.ZERO)
    private val _queue = MutableStateFlow(queueCore.snapshot())

    private var exportedRevision = Long.MIN_VALUE

    private var savedQueueRevision = Long.MIN_VALUE

    private var queueSnapshot: StoredQueue? = null

    private var playWhenReady = false

    private var offline = false

    private var heldForOffline = false

    private var pendingPlay = false

    private var pendingAdvance = false

    private var generation = 0

    private var inFlightAdvances = 0

    private var prefetchJob: Job? = null

    private var lastRequest: AudioRequest? = null

    private var retryJob: Job? = null

    private var advanceRetryJob: Job? = null

    private var retryAttempt = 0

    private var needsReload = false

    private var ticksSinceStateSave = 0

    override val state: Flow<PlayerState> = _state.asStateFlow()
    override val currentTrack: Flow<Track?> = _current.asStateFlow()
    private val positionTicker: Flow<Unit> = channelFlow {
        while (true) {
            _state.first { it == PlayerState.PLAYING }
            while (_state.value == PlayerState.PLAYING && playWhenReady && !heldForOffline) {
                refreshPosition()
                if (++ticksSinceStateSave >= STATE_SAVE_TICKS) persistState()
                send(Unit)
                delay(POSITION_POLL_MS)
            }
        }
    }.shareIn(playerScope, SharingStarted.WhileSubscribed(POSITION_KEEP_ALIVE_MS), replay = 0)

    override val position: Flow<Duration> = flow {
        coroutineScope {
            launch { positionTicker.collect { } }
            emitAll(_position.asStateFlow())
        }
    }

    override val duration: Flow<Duration> = _duration.asStateFlow()
    override val queue: Flow<Queue> = _queue.asStateFlow()

    init {
        playerScope.launch { engine.events.collect { onEngineEvent(it) } }
        playerScope.launch {
            while (true) {
                try {
                    library.offline().collect { onConnectivityChanged(it) }
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    delay(OFFLINE_RETRY_MS)
                }
            }
        }
        playerScope.launch { restoreState() }
    }

    override fun play(trackList: TrackList, index: Int) {
        val gen = ++generation
        pendingAdvance = false
        advanceRetryJob?.cancel()
        advanceRetryJob = null
        playerScope.launch {
            val items = try {
                withTimeoutOrNull(LIST_TIMEOUT_MS) { library.getList(trackList).first() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return@launch
            if (gen != generation || items.size == 0) return@launch

            val picked = items[index.coerceIn(0, items.size - 1)]
            val track = resolve(picked)
            if (gen != generation) return@launch
            if (track == null) {
                if (offline) stageOffline(trackList, items, index)
                return@launch
            }
            if (offline && !playableOffline(track)) {
                stageOffline(trackList, items, index)
                return@launch
            }

            queueCore.start(items, index) ?: return@launch
            queueCore.setTrackList(trackList)
            playWhenReady = true
            pendingPlay = false
            heldForOffline = false
            publish()
            beginTrack(track, 0)
        }
    }

    override fun play() {
        if (!queueCore.hasCurrent) {
            val head = queueCore.peekHead() ?: return
            val gen = ++generation
            playerScope.launch {
                val track = resolve(head) ?: return@launch
                if (gen != generation) return@launch
                if (offline && !playableOffline(track)) {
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

        if (pendingAdvance) {
            if (offline) {
                playWhenReady = true
                pendingPlay = false
                heldForOffline = true
                _state.value = PlayerState.PAUSED
                persistState()
                return
            }
            pendingAdvance = false
            playWhenReady = true
            pendingPlay = false
            heldForOffline = false
            advance(auto = true)
            return
        }

        playWhenReady = true
        pendingPlay = false
        heldForOffline = false
        val current = queueCore.current
        if (offline && current != null) {
            playerScope.launch {
                if (playableOffline(current)) resumeCurrent() else holdForOffline()
            }
            return
        }
        resumeCurrent()
    }

    private fun resumeCurrent() {
        if (needsReload || lastRequest == null) {
            playerScope.launch { restartCurrent() }
            return
        }
        if (_state.value != PlayerState.BUFFERING) _state.value = PlayerState.PLAYING
        engine.play()
        persistState()
    }

    override fun pause() {
        val interruptedAdvance = inFlightAdvances > 0
        generation++
        if (interruptedAdvance) {
            pendingAdvance = true
            needsReload = true
        } else {
            pendingAdvance = false
        }
        playWhenReady = false
        pendingPlay = false
        heldForOffline = false
        advanceRetryJob?.cancel()
        advanceRetryJob = null
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        if (!queueCore.hasCurrent) {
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

    override fun next() = advance(auto = false)

    override fun previous() {
        generation++
        advanceRetryJob?.cancel()
        advanceRetryJob = null
        val current = queueCore.current ?: return
        val previous = queueCore.peekPrevious()
        if (previous != null && offline) {
            playerScope.launch {
                if (playableOffline(previous)) stepBack(current) else persistState()
            }
            return
        }
        stepBack(current)
    }

    private fun stepBack(current: Track) {
        pendingAdvance = false
        when (val back = queueCore.back()) {
            is Back.Move -> {
                publish()
                playerScope.launch { beginTrack(back.track, 0) }
            }
            Back.Restart -> {
                retryAttempt = 0
                needsReload = true
                _position.value = Duration.ZERO
                if (!playWhenReady) {
                    persistState()
                } else if (offline) {
                    playerScope.launch {
                        if (playableOffline(current)) restartCurrent(positionMs = 0) else persistState()
                    }
                } else {
                    playerScope.launch { restartCurrent(positionMs = 0) }
                }
            }
            Back.None -> Unit
        }
    }

    override fun seekTo(position: Duration) {
        if (!queueCore.hasCurrent) return
        val duration = _duration.value
        val clamped = if (duration > Duration.ZERO) {
            position.coerceIn(Duration.ZERO, duration)
        } else {
            position.coerceAtLeast(Duration.ZERO)
        }
        engine.seekTo(clamped.inWholeMilliseconds)
        _position.value = clamped
        persistState()
    }

    override fun queueAdd(track: Track) {
        queueCore.add(track)
        publish()
        prefetchNext()
    }

    override fun queueMove(from: Int, to: Int) {
        queueCore.move(from, to)
        publish()
        prefetchNext()
    }

    override fun queueRemove(index: Int) {
        queueCore.remove(index)
        publish()
        prefetchNext()
    }

    fun release() {
        generation++
        refreshPosition()
        persistState()
        persistQueue(flush = true)
        persistence.close()
        playWhenReady = false
        playerJob.cancel()
        prefetchJob?.cancel()
        prefetchJob = null
        retryJob?.cancel()
        retryJob = null
        advanceRetryJob?.cancel()
        advanceRetryJob = null
        engine.release()
    }

    private fun advance(auto: Boolean) {
        if (!queueCore.hasCurrent) {
            play()
            return
        }
        val gen = ++generation
        inFlightAdvances++
        playerScope.launch {
            try {
                val pending = queueCore.peekNext()
                if (pending == null) {
                    if (gen == generation) finish()
                    return@launch
                }
                val track = resolve(pending)
                if (gen != generation) return@launch
                if (track == null) {
                    if (auto) {
                        pendingAdvance = true
                        needsReload = true
                        _state.value = PlayerState.PAUSED
                        persistState()
                        scheduleAdvanceRetry()
                    }
                    return@launch
                }
                if (offline && !playableOffline(track)) {
                    if (auto) {
                        pendingAdvance = true
                        needsReload = true
                        _state.value = PlayerState.PAUSED
                        persistState()
                    }
                    return@launch
                }

                queueCore.advance() ?: run {
                    finish()
                    return@launch
                }
                advanceRetryJob?.cancel()
                advanceRetryJob = null
                pendingAdvance = false
                retryAttempt = 0
                publish()
                beginTrack(track, 0)
            } finally {
                inFlightAdvances--
            }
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

    private suspend fun resolve(item: Entry<Track>): Track? {
        synchronized(resolvedLock) { resolved[item]?.let { return it } }
        val track = try {
            withContext(resolveDispatcher) {
                withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                    item.peek() ?: item.observe().firstOrNull { it != null }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        synchronized(resolvedLock) {
            if (resolved.size >= RESOLVED_CACHE_SIZE) resolved.clear()
            resolved[item] = track
        }
        return track
    }

    private suspend fun beginTrack(track: Track, positionMs: Long) {
        queueCore.setCurrent(track)
        _current.value = track
        _duration.value = track.duration
        _position.value = positionMs.milliseconds
        _state.value = PlayerState.BUFFERING
        publish()
        scrobbler.onTrack(track)

        if (offline && !playableOffline(track)) {
            heldForOffline = true
            needsReload = true
            lastRequest = null
            retryJob?.cancel()
            retryJob = null
            retryAttempt = 0
            _state.value = PlayerState.PAUSED
            persistState()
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
            persistState()
            return
        }
        lastRequest = request
        needsReload = false
        loadCurrent(request, positionMs)
    }

    private suspend fun requestFor(track: Track): AudioRequest? {
        requests[track.id]?.let { return it }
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
            if (requests.size >= REQUEST_CACHE_SIZE) requests.clear()
            requests[track.id] = request
        }
        return request
    }

    private suspend fun playableOffline(track: Track): Boolean =
        track.offline || requestFor(track)?.local == true

    private fun prefetchNext() {
        if (!playWhenReady) return
        val track = queueCore.peekNext()?.peek() ?: return
        if (requests.containsKey(track.id)) return
        prefetchJob?.cancel()
        prefetchJob = playerScope.launch {
            val request = requestFor(track) ?: return@launch
            if (offline && !request.local) requests.remove(track.id)
        }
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

    private suspend fun restartCurrent(positionMs: Long = _position.value.inWholeMilliseconds) {
        val track = queueCore.current ?: return
        if (offline && !playableOffline(track)) {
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
            persistState()
            return
        }
        lastRequest = request
        loadCurrent(request, positionMs)
    }

    private suspend fun scheduleRetry() {
        val track = queueCore.current ?: return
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
            if (!playWhenReady || queueCore.current?.id != track.id) return@launch
            if (offline && !playableOffline(track)) {
                heldForOffline = true
                _state.value = PlayerState.PAUSED
                persistState()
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

    private fun scheduleAdvanceRetry() {
        if (retryAttempt >= maxLoadRetries) return
        retryAttempt++
        val wait = retryDelay(retryAttempt)
        val gen = generation
        advanceRetryJob?.cancel()
        advanceRetryJob = playerScope.launch {
            delay(wait)
            if (gen != generation) return@launch
            if (!playWhenReady || !pendingAdvance || offline) return@launch
            advance(auto = true)
        }
    }

    private fun holdForOffline() {
        if (!queueCore.hasCurrent) return
        refreshPosition()
        heldForOffline = true
        needsReload = true
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        engine.pause()
        if (_state.value != PlayerState.STOPPED) _state.value = PlayerState.PAUSED
        persistState()
    }

    private suspend fun onConnectivityChanged(nowOffline: Boolean) {
        val wasOffline = offline
        offline = nowOffline

        if (nowOffline) {
            val track = queueCore.current
            if (track != null && !playableOffline(track)) {
                holdForOffline()
            } else {
                persistState()
            }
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

    private suspend fun onEngineEvent(event: EngineEvent) {
        when (event) {
            EngineEvent.Buffering -> {
                if (!queueCore.hasCurrent) return
                if (heldForOffline || !playWhenReady) return
                _state.value = PlayerState.BUFFERING
            }

            EngineEvent.Ready -> {
                if (!queueCore.hasCurrent) return
                if (playWhenReady) needsReload = false
                retryAttempt = 0
                val current = queueCore.current
                _state.value = when {
                    offline && current != null && !playableOffline(current) -> PlayerState.PAUSED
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
                advance(auto = true)
            }

            EngineEvent.Interrupted -> {
                if (!queueCore.hasCurrent) return
                refreshPosition()
                playWhenReady = false
                heldForOffline = false
                pendingPlay = false
                _state.value = PlayerState.PAUSED
                persistState()
            }

            EngineEvent.Resumed -> {
                if (!queueCore.hasCurrent) return
                if (heldForOffline || offline && queueCore.current?.let { !playableOffline(it) } == true) {
                    return
                }
                playWhenReady = true
                needsReload = false
                _state.value = PlayerState.PLAYING
                refreshPosition()
                persistState()
            }

            is EngineEvent.Failed -> {
                if (!queueCore.hasCurrent) return
                val current = queueCore.current
                if (offline && current != null && !playableOffline(current)) {
                    holdForOffline()
                    return
                }
                current?.let { requests.remove(it.id) }
                needsReload = true
                _state.value = PlayerState.PAUSED
                if (playWhenReady) scheduleRetry() else persistState()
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

    private suspend fun restoreState() {
        val gen = generation
        val stored = try {
            withTimeoutOrNull(RESTORE_TIMEOUT_MS) {
                withContext(persistDispatcher) {
                    store.load()?.let { loaded -> loaded to QueueCodec.decode(loaded.queue) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        if (gen != generation) return

        val queue = stored.second ?: return
        val storedPlayback = stored.first
        val source = storedPlayback.trackList
            ?.takeIf { it != TrackList.Empty }
            ?.let { list ->
                try {
                    withTimeoutOrNull(LIST_TIMEOUT_MS) { library.getList(list).first() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        if (gen != generation) return

        queueCore.setTrackList(storedPlayback.trackList)
        if (!queueCore.restore(queue, source)) {
            publish(save = false)
            return
        }

        val current = queue.current
        val snapshot = queueCore.snapshot()
        _current.value = current
        _duration.value = current?.duration ?: Duration.ZERO
        _position.value = if (_duration.value > Duration.ZERO) {
            storedPlayback.position.coerceIn(Duration.ZERO, _duration.value)
        } else {
            storedPlayback.position.coerceAtLeast(Duration.ZERO)
        }
        playWhenReady = storedPlayback.playWhenReady
        heldForOffline = false
        needsReload = true
        lastRequest = null
        _state.value = when {
            current == null && snapshot.activeQueue.size + snapshot.passiveQueue.size == 0 ->
                PlayerState.STOPPED
            else -> PlayerState.PAUSED
        }
        scrobbler.reset()
        if (current != null) scrobbler.onTrack(current)
        publish(save = false)

        if (current != null && storedPlayback.playWhenReady) {
            beginTrack(current, _position.value.inWholeMilliseconds)
        }
    }

    private fun finish() {
        generation++
        retryJob?.cancel()
        retryJob = null
        advanceRetryJob?.cancel()
        advanceRetryJob = null
        retryAttempt = 0
        needsReload = true
        lastRequest = null
        playWhenReady = false
        heldForOffline = false
        pendingPlay = false
        pendingAdvance = false
        engine.seekTo(0)
        engine.pause()
        _position.value = Duration.ZERO
        _state.value = if (queueCore.hasCurrent) PlayerState.PAUSED else PlayerState.STOPPED
        scrobbler.reset()
        publish()
    }

    private fun publish(save: Boolean = true) {
        val snapshot = queueCore.snapshot()
        if (_queue.value !== snapshot) _queue.value = snapshot
        if (save) {
            persistQueue()
            persistState()
        }
    }

    private fun persistQueue(flush: Boolean = false) {
        val revision = queueCore.revision
        if (!flush && revision == savedQueueRevision) return
        savedQueueRevision = revision
        persistence.submitQueue(exportedQueue(revision), queueCore.trackList(), flush)
    }

    private fun persistState() {
        ticksSinceStateSave = 0
        persistence.submitState(_position.value, playWhenReady)
    }

    private fun exportedQueue(revision: Long): StoredQueue {
        val cached = queueSnapshot
        if (cached != null && exportedRevision == revision) return cached
        return queueCore.export().also {
            queueSnapshot = it
            exportedRevision = revision
        }
    }

    private companion object {
        const val TAG = "PlaybackController"

        const val POSITION_POLL_MS = 250L

        const val POSITION_KEEP_ALIVE_MS = 5_000L

        const val OFFLINE_RETRY_MS = 30_000L

        const val STATE_SAVE_TICKS = 20

        const val REQUEST_CACHE_SIZE = 8

        const val DEFAULT_MAX_LOAD_RETRIES = Int.MAX_VALUE

        const val MAX_RETRY_SHIFT = 5

        const val RESOLVED_CACHE_SIZE = 1024

        const val RESOLVE_TIMEOUT_MS = 10_000L

        const val LIST_TIMEOUT_MS = 15_000L

        const val RESTORE_TIMEOUT_MS = 5_000L

        val DEFAULT_RETRY_BASE = 1.seconds
    }
}
