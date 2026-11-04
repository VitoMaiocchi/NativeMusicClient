/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Player implementation over the dummy catalog. Owns the queue in memory and ticks the position.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DummyPlayer(private val catalog: DummyCatalog) : Player {

    private val audio = DummyAudioPlayer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()

    private val queued = ArrayList<Track>()
    private var activeSize = 0
    private val history = ArrayDeque<Track>()
    private var trackList: TrackList = TrackList.Empty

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
        val tracks = catalog.tracksOf(trackList)
        if (tracks.isEmpty()) return
        val start = index.coerceIn(0, tracks.size - 1)
        val from = tracks[start]
        scope.launch {
            lock.withLock {
                this@DummyPlayer.trackList = trackList
                queued.clear()
                queued.addAll(tracks.subList(start + 1, tracks.size))
                activeSize = 0
                history.clear()
                startTrack(from)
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
                    audio.start(current.id.hashCode())
                }
            }
        }
    }

    override fun pause() {
        scope.launch {
            lock.withLock {
                _state.value = PlayerState.PAUSED
                audio.stop()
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
                _current.value?.let { queued.add(0, it) }
                startTrack(previous, resume)
            }
        }
    }

    override fun seekTo(position: Duration) {
        val duration = _duration.value
        _position.value = position.coerceIn(Duration.ZERO, if (duration > Duration.ZERO) duration else position)
    }

    override fun queueAdd(track: Track) {
        scope.launch {
            lock.withLock {
                queued.add(activeSize, track)
                activeSize++
                publishQueue()
            }
        }
    }

    override fun queueMove(from: Int, to: Int) {
        if (from == to) return
        scope.launch {
            lock.withLock {
                if (from !in queued.indices) return@withLock
                val item = queued.removeAt(from)
                val target = to.coerceIn(0, queued.size)
                queued.add(target, item)
                activeSize = when {
                    from < activeSize && target >= activeSize -> activeSize - 1
                    from >= activeSize && target < activeSize -> activeSize + 1
                    else -> activeSize
                }.coerceIn(0, queued.size)
                publishQueue()
            }
        }
    }

    override fun queueRemove(index: Int) {
        scope.launch {
            lock.withLock {
                if (index !in queued.indices) return@withLock
                queued.removeAt(index)
                if (index < activeSize) activeSize--
                publishQueue()
            }
        }
    }

    private fun advanceLocked(resume: Boolean = true) {
        if (queued.isEmpty()) {
            audio.stop()
            _current.value = null
            _position.value = Duration.ZERO
            _duration.value = Duration.ZERO
            _state.value = PlayerState.STOPPED
            publishQueue()
            return
        }
        if (activeSize > 0) activeSize--
        startTrack(queued.removeAt(0), resume)
    }

    private fun startTrack(track: Track, resume: Boolean = true) {
        _current.value = track
        _position.value = Duration.ZERO
        _duration.value = track.duration
        if (resume) {
            _state.value = PlayerState.PLAYING
            audio.start(track.id.hashCode())
        } else {
            _state.value = PlayerState.PAUSED
            audio.stop()
        }
        publishQueue()
    }

    private fun publishQueue() {
        _queue.value = snapshot()
    }

    private fun snapshot(): Queue = Queue(
        trackList = trackList,
        current = _current.value,
        activeQueue = DummyLazyList(queued.take(activeSize)),
        passiveQueue = DummyLazyList(queued.drop(activeSize)),
    )

    private companion object {
        const val TickMillis = 250L
    }
}
