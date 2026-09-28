package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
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
 * Does not stream: it advances a clock, moves through [DummyData] and hands the
 * current track to [PlaceholderAudio], so the ui gets a queue that changes on
 * its own and something to listen to. Row 0 of [rows] is always the current track.
 */
class DummyPlayer(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
) : Player {

    private val rows = MutableStateFlow<List<Track>>(emptyList())

    /** One per queue entry, handed out again for the same entry: see [DummyTrackListItem]. */
    private val listItems = mutableMapOf<String, DummyTrackListItem>()

    private val audio = PlaceholderAudio()

    /** Rows just after the current one that the user queued. The rest is autoplay. */
    private var activeSize = 0

    private var trackList: TrackList = TrackList.Empty
    private var ticker: Job? = null

    private val _state = MutableStateFlow(PlayerState.STOPPED)
    private val _position = MutableStateFlow(Duration.ZERO)

    override val state: Flow<PlayerState> = _state
    override val position: Flow<Duration> = _position
    override val currentTrack: Flow<Track?> = rows.map { it.firstOrNull() }
    override val duration: Flow<Duration> = rows.map { it.firstOrNull()?.duration ?: Duration.ZERO }

    override val queue: Flow<Queue> = rows.map { r ->
        Queue(
            current = r.firstOrNull()?.let(::listItem),
            activeQueue = r.drop(1).take(activeSize).map(::listItem),
            passiveQueue = r.drop(1 + activeSize).map(::listItem),
            trackList = trackList,
        )
    }

    /**
     * The item for a queue entry: the same instance every time that entry is
     * asked about, so the ui can tell entries apart by identity and not just by
     * which track they happen to name.
     */
    private fun listItem(track: Track): DummyTrackListItem =
        listItems.getOrPut(keyOf(track)) { DummyTrackListItem(track) }

    /** Rows can repeat a track, so each occurrence is its own entry. */
    private fun keyOf(track: Track): String {
        val occurrence = rows.value.indexOf(track) + 1
        return "${track.id}#$occurrence"
    }

    override fun play(trackList: TrackList, index: Int) {
        listItems.clear()
        scope.launch {
            val items = library.getTracks(trackList).first()
            if (items.isEmpty()) return@launch
            // The rows before the tapped one are not part of the queue, so they
            // are left unresolved; the row that was tapped and everything after
            // it makes up the queue, whether or not their page is cached yet.
            val from = index.coerceIn(0, items.lastIndex)
            val tracks = items.drop(from).mapNotNull { it.fetch().firstOrNull { t -> t != null } }
            if (tracks.isEmpty()) return@launch
            this@DummyPlayer.trackList = trackList
            activeSize = 0
            rows.value = tracks
            _position.value = Duration.ZERO
            _state.value = PlayerState.PLAYING
            audio.play(rows.value.first())
            startTicker()
        }
    }

    override fun play() {
        val current = rows.value.firstOrNull() ?: return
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
        rows.value = r.drop(1)
        _position.value = Duration.ZERO
        if (_state.value == PlayerState.PLAYING) audio.play(rows.value.first())
    }

    /** There is no history, so this restarts the current track. */
    override fun previous() {
        _position.value = Duration.ZERO
    }

    override fun seekTo(position: Duration) {
        _position.value = position.coerceIn(Duration.ZERO, rows.value.firstOrNull()?.duration ?: Duration.ZERO)
    }

    override fun queueAdd(track: Track) {
        val r = rows.value.toMutableList()
        if (r.isEmpty()) return
        r.add((1 + activeSize).coerceAtMost(r.size), track)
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

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                delay(1.seconds)
                val current = rows.value.firstOrNull() ?: break
                val advanced = _position.value + 1.seconds
                if (advanced >= current.duration) next() else _position.value = advanced
            }
        }
    }

    private fun stop() {
        audio.stop()
        listItems.clear()
        rows.value = emptyList()
        activeSize = 0
        trackList = TrackList.Empty
        _position.value = Duration.ZERO
        _state.value = PlayerState.STOPPED
        ticker?.cancel()
        ticker = null
    }
}
