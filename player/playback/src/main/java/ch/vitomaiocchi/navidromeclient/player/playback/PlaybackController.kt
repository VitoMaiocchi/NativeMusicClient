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
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.StoredPlayback
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import java.util.IdentityHashMap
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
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
) : Player {

    private val playerJob = SupervisorJob(scope.coroutineContext[Job])
    private val playerScope = CoroutineScope(
        scope.coroutineContext + playerJob + CoroutineExceptionHandler { _, error ->
            Log.w(TAG, "player task failed", error)
        },
    )
    private val persistScope = CoroutineScope(
        scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]) + persistDispatcher,
    )
    private val saveChannel = Channel<SaveTask>(Channel.CONFLATED)
    private val saverJob: Job = persistScope.launch {
        var encodedRevision = -1L
        var encodedQueue = ""
        for (task in saveChannel) {
            val text = if (task.revision != encodedRevision) {
                QueueCodec.encode(task.queue).also {
                    encodedQueue = it
                    encodedRevision = task.revision
                }
            } else {
                encodedQueue
            }
            try {
                store.save(
                    StoredPlayback(
                        queue = text,
                        trackList = task.trackList,
                        position = task.position,
                        playWhenReady = task.playWhenReady,
                    )
                )
            } catch (e: Exception) {
                Unit
            }
        }
    }
    private val scrobbler = Scrobbler(library, playerScope)
    private val queueCore = QueueCore()

    private val resolved = IdentityHashMap<Entry<Track>, Track>()

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _current = MutableStateFlow<Track?>(null)
    private val _position = MutableStateFlow(Duration.ZERO)
    private val _duration = MutableStateFlow(Duration.ZERO)
    private val _queue = MutableStateFlow(queueCore.snapshot())

    private var queueRevision = 0L

    private var exportedRevision = -1L

    private var queueSnapshot: StoredQueue? = null

    private var playWhenReady = false

    private var offline = false

    private var heldForOffline = false

    private var pendingPlay = false

    private var pendingAdvance = false

    private var generation = 0

    private var advanceInFlight = false

    private var ticker: Job? = null

    private var lastRequest: AudioRequest? = null

    private var retryJob: Job? = null

    private var advanceRetryJob: Job? = null

    private var retryAttempt = 0

    private var needsReload = false

    private var lastPersistedAt = 0L

    override val state: Flow<PlayerState> = _state.asStateFlow()
    override val currentTrack: Flow<Track?> = _current.asStateFlow()
    override val position: Flow<Duration> = _position.asStateFlow()
    override val duration: Flow<Duration> = _duration.asStateFlow()
    override val queue: Flow<Queue> = _queue.asStateFlow()

    init {
        playerScope.launch { engine.events.collect(::onEngineEvent) }
        playerScope.launch {
            while (true) {
                try {
                    library.offline().collect(::onConnectivityChanged)
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    delay(OFFLINE_RETRY_MS)
                }
            }
        }
        playerScope.launch { restoreState() }
        ticker = playerScope.launch {
            while (true) {
                _state.first { it == PlayerState.PLAYING }
                while (playWhenReady && !heldForOffline && _state.value == PlayerState.PLAYING) {
                    delay(POSITION_POLL_MS)
                    if (!playWhenReady || heldForOffline || _state.value != PlayerState.PLAYING) break
                    refreshPosition()
                    persistPositionPeriodically()
                }
            }
        }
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
                persist()
                return
            }
            pendingAdvance = false
            playWhenReady = true
            pendingPlay = false
            heldForOffline = false
            advance(auto = true)
            return
        }

        val current = queueCore.current
        if (offline && current != null && !playableOffline(current)) {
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
        if (_state.value != PlayerState.BUFFERING) _state.value = PlayerState.PLAYING
        engine.play()
        persist()
    }

    override fun pause() {
        val interruptedAdvance = advanceInFlight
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
        advanceRetryJob?.cancel()
        advanceRetryJob = null
        val current = queueCore.current ?: return
        val previous = queueCore.peekPrevious()
        if (previous != null && offline && !playableOffline(previous)) {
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
                if (offline && !playableOffline(current)) {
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
        val duration = _duration.value
        val clamped = if (duration > Duration.ZERO) {
            position.coerceIn(Duration.ZERO, duration)
        } else {
            position.coerceAtLeast(Duration.ZERO)
        }
        engine.seekTo(clamped.inWholeMilliseconds)
        _position.value = clamped
        persist()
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
        saveChannel.close()
        playWhenReady = false
        playerJob.cancel()
        ticker?.cancel()
        ticker = null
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
        advanceInFlight = true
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
                        persist()
                        scheduleAdvanceRetry()
                    }
                    return@launch
                }
                if (offline && !playableOffline(track)) {
                    if (auto) {
                        pendingAdvance = true
                        needsReload = true
                        _state.value = PlayerState.PAUSED
                        persist()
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
                advanceInFlight = false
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
        resolved[item]?.let { return it }
        val track = try {
            item.peek() ?: withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                item.observe().firstOrNull { it != null }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        if (resolved.size >= RESOLVED_CACHE_SIZE) resolved.clear()
        resolved[item] = track
        return track
    }

    private fun beginTrack(track: Track, positionMs: Long) {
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
    }

    private fun requestFor(track: Track): AudioRequest? {
        val source = try {
            library.audioSource(track)
        } catch (e: Exception) {
            AudioSource.Failed
        }
        return when (source) {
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
    }

    private fun playableOffline(track: Track): Boolean =
        track.offline || requestFor(track)?.local == true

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
            persist()
            return
        }
        lastRequest = request
        loadCurrent(request, positionMs)
    }

    private fun scheduleRetry() {
        val track = queueCore.current ?: return
        if (offline && !playableOffline(track)) {
            holdForOffline()
            return
        }
        if (retryAttempt >= maxLoadRetries) {
            persist()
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
                persist()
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
        persist()
    }

    private fun onConnectivityChanged(nowOffline: Boolean) {
        val wasOffline = offline
        offline = nowOffline

        if (nowOffline) {
            val track = queueCore.current
            if (track != null && !playableOffline(track)) {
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

    private fun onEngineEvent(event: EngineEvent) {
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
                persist()
            }

            EngineEvent.Ended -> {
                if (!playWhenReady) {
                    needsReload = true
                    _state.value = PlayerState.PAUSED
                    persist()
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
                engine.pause()
                _state.value = PlayerState.PAUSED
                persist()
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
                persist()
            }

            is EngineEvent.Failed -> {
                if (!queueCore.hasCurrent) return
                val current = queueCore.current
                if (offline && current != null && !playableOffline(current)) {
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

    private suspend fun restoreState() {
        val gen = generation
        val stored = try {
            withTimeoutOrNull(RESTORE_TIMEOUT_MS) {
                withContext(persistDispatcher) { store.load() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        if (gen != generation) return

        val queue = QueueCodec.decode(stored.queue) ?: return
        val source = stored.trackList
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

        queueCore.setTrackList(stored.trackList)
        if (!queueCore.restore(queue, source)) {
            publish(save = false)
            return
        }

        val current = queue.current
        val snapshot = queueCore.snapshot()
        _current.value = current
        _duration.value = current?.duration ?: Duration.ZERO
        _position.value = if (_duration.value > Duration.ZERO) {
            stored.position.coerceIn(Duration.ZERO, _duration.value)
        } else {
            stored.position.coerceAtLeast(Duration.ZERO)
        }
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
        if (current != null) scrobbler.onTrack(current)
        publish(save = false)

        if (current != null && stored.playWhenReady) {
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
        queueRevision++
        _queue.value = queueCore.snapshot()
        if (save) persist()
    }

    private fun persist() {
        lastPersistedAt = System.currentTimeMillis()
        saveChannel.trySend(
            SaveTask(
                revision = queueRevision,
                queue = exportedQueue(),
                trackList = queueCore.trackList(),
                position = _position.value,
                playWhenReady = playWhenReady,
            )
        )
    }

    private fun exportedQueue(): StoredQueue {
        val cached = queueSnapshot
        if (cached != null && exportedRevision == queueRevision) return cached
        return queueCore.export().also {
            queueSnapshot = it
            exportedRevision = queueRevision
        }
    }

    private fun persistPositionPeriodically() {
        val now = System.currentTimeMillis()
        if (now - lastPersistedAt >= POSITION_PERSIST_INTERVAL_MS) persist()
    }

    private data class SaveTask(
        val revision: Long,
        val queue: StoredQueue,
        val trackList: TrackList,
        val position: Duration,
        val playWhenReady: Boolean,
    )

    private companion object {
        const val TAG = "PlaybackController"

        const val POSITION_POLL_MS = 250L

        const val OFFLINE_RETRY_MS = 30_000L

        const val POSITION_PERSIST_INTERVAL_MS = 2_000L

        const val DEFAULT_MAX_LOAD_RETRIES = Int.MAX_VALUE

        const val MAX_RETRY_SHIFT = 5

        const val RESOLVED_CACHE_SIZE = 1024

        const val RESOLVE_TIMEOUT_MS = 10_000L

        const val LIST_TIMEOUT_MS = 15_000L

        const val RESTORE_TIMEOUT_MS = 5_000L

        val DEFAULT_RETRY_BASE = 1.seconds
    }
}
