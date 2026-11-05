/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Player implementation that keeps the queue in memory, resolves tracks through whatever MediaLibrary is installed, and plays their real audio source.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class DummyPlayer(
    private val library: MediaLibrary,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    context: Context? = null,
) : Player {

    private val audio = DummyAudioPlayer(context)
    private val lock = Mutex()

    private var trackList: TrackList = TrackList.Empty
    private var source: LazyList<Track>? = null
    private var sourceIndex = 0
    private val active = ArrayList<Track>()
    private val history = ArrayDeque<Track>()

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _current = MutableStateFlow<Track?>(null)
    private val _position = MutableStateFlow(Duration.ZERO)
    private val _duration = MutableStateFlow(Duration.ZERO)
    private val _queue = MutableStateFlow(snapshot())

    override val state: Flow<PlayerState> = _state.asStateFlow()
    override val currentTrack: Flow<Track?> = _current.asStateFlow()
    override val position: Flow<Duration> = _position.asStateFlow()
    override val duration: Flow<Duration> = _duration.asStateFlow()
    override val queue: Flow<Queue> = _queue.asStateFlow()

    init {
        scope.launch {
            while (isActive) {
                delay(TickMillis)
                if (_state.value != PlayerState.PLAYING) continue
                val total = _duration.value
                val next = _position.value + TickMillis.milliseconds
                if (total > Duration.ZERO && next >= total) {
                    lock.withLock { advanceLocked() }
                } else {
                    _position.value = next
                }
            }
        }
    }

    override fun play(trackList: TrackList, index: Int) {
        if (trackList == TrackList.Empty) return
        scope.launch {
            val list = runCatching { library.getList(trackList).first() }.getOrNull() ?: return@launch
            if (list.size == 0) return@launch
            val start = index.coerceIn(0, list.size - 1)
            val track = valueOf(list[start]) ?: return@launch
            val audioSource = sourceOf(track)
            lock.withLock {
                this@DummyPlayer.trackList = trackList
                active.clear()
                history.clear()
                this@DummyPlayer.source = list
                sourceIndex = start + 1
                startLocked(track, audioSource, resume = true)
            }
        }
    }

    override fun pause() {
        scope.launch {
            lock.withLock {
                _state.value = PlayerState.PAUSED
                audio.pause()
            }
        }
    }

    override fun play() {
        scope.launch {
            lock.withLock {
                val current = _current.value
                if (current == null) {
                    advanceLocked(true)
                } else {
                    _state.value = PlayerState.PLAYING
                    if (!audio.resume()) {
                        startLocked(current, sourceOf(current), resume = true, position = _position.value)
                    }
                }
            }
        }
    }

    override fun next() {
        scope.launch {
            lock.withLock {
                val resume = _state.value == PlayerState.PLAYING
                _current.value?.let { history.addLast(it) }
                advanceLocked(resume)
            }
        }
    }

    override fun previous() {
        scope.launch {
            lock.withLock {
                val resume = _state.value == PlayerState.PLAYING
                val previous = history.removeLastOrNull() ?: return@withLock
                _current.value?.let { active.add(0, it) }
                startTrack(previous, resume)
            }
        }
    }

    override fun seekTo(position: Duration) {
        val duration = _duration.value
        val target = position.coerceIn(Duration.ZERO, if (duration > Duration.ZERO) duration else position)
        _position.value = target
        scope.launch { audio.seekTo(target.inWholeMilliseconds) }
    }

    override fun queueAdd(track: Track) {
        scope.launch {
            lock.withLock {
                active.add(track)
                publishQueue()
            }
        }
    }

    override fun queueMove(from: Int, to: Int) {
        if (from == to) return
        scope.launch {
            lock.withLock {
                val queued = materializeLocked()
                if (from !in queued.indices) {
                    adoptLocked(queued, active.size)
                    return@withLock
                }
                val item = queued.removeAt(from)
                val target = to.coerceIn(0, queued.size)
                queued.add(target, item)
                val activeCount = active.size
                val adjusted = when {
                    from < activeCount && target >= activeCount -> activeCount - 1
                    from >= activeCount && target < activeCount -> activeCount + 1
                    else -> activeCount
                }.coerceIn(0, queued.size)
                adoptLocked(queued, adjusted)
                publishQueue()
            }
        }
    }

    override fun queueRemove(index: Int) {
        if (index < 0) return
        scope.launch {
            lock.withLock {
                if (index < active.size) {
                    active.removeAt(index)
                    publishQueue()
                    return@withLock
                }
                val queued = materializeLocked()
                if (index in queued.indices) queued.removeAt(index)
                adoptLocked(queued, active.size)
                publishQueue()
            }
        }
    }

    private suspend fun advanceLocked(resume: Boolean = true) {
        val next = takeNextLocked()
        if (next == null) {
            audio.stop()
            _current.value = null
            _position.value = Duration.ZERO
            _duration.value = Duration.ZERO
            _state.value = PlayerState.STOPPED
            publishQueue()
            return
        }
        startTrack(next, resume)
    }

    private suspend fun takeNextLocked(): Track? {
        if (active.isNotEmpty()) return active.removeAt(0)
        val list = source ?: return null
        while (sourceIndex < list.size) {
            val entry = list[sourceIndex]
            sourceIndex++
            valueOf(entry)?.let { return it }
        }
        return null
    }

    private suspend fun valueOf(entry: Entry<Track>): Track? =
        entry.peek() ?: withTimeoutOrNull(ResolveTimeoutMillis) { entry.observe().first { it != null } }

    private suspend fun materializeLocked(): MutableList<Track> {
        val queued = ArrayList<Track>(active)
        val list = source
        if (list != null) {
            for (i in sourceIndex until list.size) valueOf(list[i])?.let { queued += it }
        }
        return queued
    }

    private fun adoptLocked(queued: List<Track>, activeCount: Int) {
        val split = activeCount.coerceIn(0, queued.size)
        active.clear()
        active.addAll(queued.subList(0, split))
        source = DummyLazyList(ArrayList(queued.subList(split, queued.size)))
        sourceIndex = 0
    }

    private suspend fun startTrack(track: Track, resume: Boolean = true, position: Duration = Duration.ZERO) {
        startLocked(track, sourceOf(track), resume, position)
    }

    private fun startLocked(
        track: Track,
        audioSource: AudioSource,
        resume: Boolean = true,
        position: Duration = Duration.ZERO,
    ) {
        _current.value = track
        _position.value = position
        _duration.value = track.duration
        if (resume) {
            _state.value = PlayerState.PLAYING
            val expectedMs = track.duration.inWholeMilliseconds
            if (!audio.play(audioSource, position.inWholeMilliseconds, expectedMs)) {
                _state.value = PlayerState.PAUSED
            }
        } else {
            _state.value = PlayerState.PAUSED
            audio.stop()
        }
        publishQueue()
    }

    private suspend fun sourceOf(track: Track): AudioSource =
        withContext(Dispatchers.IO) {
            try {
                library.audioSource(track)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AudioSource.Failed
            }
        }

    private fun publishQueue() {
        _queue.value = snapshot()
    }

    private fun snapshot(): Queue = Queue(
        trackList = trackList,
        current = _current.value,
        activeQueue = DummyLazyList(ArrayList(active)),
        passiveQueue = source?.let { it.slice(sourceIndex, it.size - sourceIndex) } ?: DummyLazyList(emptyList()),
    )

    private companion object {
        const val TickMillis = 250L

        const val ResolveTimeoutMillis = 10_000L
    }
}
