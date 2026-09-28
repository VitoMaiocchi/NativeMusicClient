package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Does not stream: it advances a clock, walks the rows it was handed and plays a
 * placeholder tone, so the ui gets a queue that changes on its own and something
 * to listen to. Row 0 of [rows] is always the current track.
 *
 * The queue keeps [TrackListItem]s, not resolved tracks: a tracklist of thousands
 * is handed over whole, but only the row that has to play is read. Starting a
 * track touches one row, skipping touches one more, and the rest are read when
 * the player actually reaches them - resolving the whole tail up front is what
 * made the player crawl on a big list.
 */
class DummyPlayer(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
) : Player {

    /** One entry per queue row, in play order. Row 0 is the current track. */
    private val rows = MutableStateFlow<List<TrackListItem>>(emptyList())

    /** The resolved track behind row 0; null while it is still being read. */
    private val current = MutableStateFlow<Track?>(null)

    private val audio = PlaceholderAudio()

    /** Rows just after the current one that the user queued. The rest is autoplay. */
    private var activeSize = 0

    private var trackList: TrackList = TrackList.Empty
    private var ticker: Job? = null

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _position = MutableStateFlow(Duration.ZERO)

    override val state: Flow<PlayerState> = _state
    override val position: Flow<Duration> = _position
    override val currentTrack: Flow<Track?> = current
    override val duration: Flow<Duration> = current.map { it?.duration ?: Duration.ZERO }

    override val queue: Flow<Queue> = rows.map { r ->
        Queue(
            current = r.firstOrNull(),
            activeQueue = r.drop(1).take(activeSize),
            passiveQueue = r.drop(1 + activeSize),
            trackList = trackList,
        )
    }

    override fun play(trackList: TrackList, index: Int) {
        scope.launch {
            val items = library.getTracks(trackList).first()
            if (items.isEmpty()) return@launch
            // The rows before the tapped one are not part of the queue, so they
            // are left unresolved; the row that was tapped and everything after
            // it makes up the queue. Only the tapped row is read to start.
            val from = index.coerceIn(0, items.lastIndex)
            val queue = items.drop(from)
            val first = queue.first().fetch().firstOrNull { it != null } ?: return@launch
            this@DummyPlayer.trackList = trackList
            activeSize = 0
            rows.value = queue
            _state.value = PlayerState.PLAYING
            show(first)
            startTicker()
        }
    }

    override fun play() {
        val current = current.value ?: return
        _state.value = PlayerState.PLAYING
        audio.play(current)
        startTicker()
    }

    override fun pause() {
        if (rows.value.isEmpty()) return
        _state.value = PlayerState.PAUSED
        audio.pause()
        ticker?.cancel()
        ticker = null
    }

    override fun next() {
        val r = rows.value
        if (r.size <= 1) {
            stop()
            return
        }
        // The popped row was the current one, so it was not one of the queued
        // rows: for the queued section to keep its size the first autoplay row
        // takes its place, rather than growing the section behind the user's back.
        if (activeSize > 0) activeSize--
        val rest = r.drop(1)
        rows.value = rest
        resolve(rest.first())
    }

    /** There is no history, so this restarts the current track. */
    override fun previous() {
        _position.value = Duration.ZERO
    }

    override fun seekTo(position: Duration) {
        _position.value = position.coerceIn(Duration.ZERO, current.value?.duration ?: Duration.ZERO)
    }

    override fun queueAdd(track: Track) {
        val r = rows.value.toMutableList()
        if (r.isEmpty()) return
        r.add((1 + activeSize).coerceAtMost(r.size), DummyTrackListItem(track))
        activeSize++
        rows.value = r
    }

    /**
     * Indices are the same ones the ui uses: the queue it shows is activeQueue
     * followed by passiveQueue, with the current track left out. [rows] keeps
     * the current track at 0, so every index here is one lower.
     */
    override fun queueMove(from: Int, to: Int) {
        val queueSize = rows.value.size - 1
        if (from !in 0 until queueSize || to !in 0 until queueSize) return

        val moved = rows.value.toMutableList()
        moved.add(to + 1, moved.removeAt(from + 1))
        rows.value = moved

        // Pinning: dragging across the queued/autoplay boundary moves the boundary.
        activeSize = when {
            from < activeSize && to >= activeSize -> activeSize - 1
            from >= activeSize && to < activeSize -> activeSize + 1
            else -> activeSize
        }
    }

    override fun queueRemove(index: Int) {
        val queueSize = rows.value.size - 1
        if (index !in 0 until queueSize) return
        rows.value = rows.value.toMutableList().apply { removeAt(index + 1) }
        if (index < activeSize) activeSize--
    }

    /** Reads the row now at the head of the queue and makes it the current track. */
    private fun resolve(item: TrackListItem) {
        scope.launch {
            val track = item.fetch().firstOrNull { it != null } ?: return@launch
            // A later command may have moved on while that page was loading.
            if (rows.value.firstOrNull() !== item) return@launch
            show(track)
        }
    }

    /** Row 0 just changed: reset the clock and, if playing, start its tone. */
    private fun show(track: Track) {
        _position.value = Duration.ZERO
        current.value = track
        if (_state.value == PlayerState.PLAYING) audio.play(track)
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                delay(1.seconds)
                val playing = current.value ?: continue
                val advanced = _position.value + 1.seconds
                if (advanced >= playing.duration) next() else _position.value = advanced
            }
        }
    }

    private fun stop() {
        audio.stop()
        rows.value = emptyList()
        current.value = null
        activeSize = 0
        trackList = TrackList.Empty
        _position.value = Duration.ZERO
        _state.value = PlayerState.STOPPED
        ticker?.cancel()
        ticker = null
    }
}
