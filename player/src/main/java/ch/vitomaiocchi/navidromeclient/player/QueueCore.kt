package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The queue, as plain data. It stores *runs* of a source list, not items: a
 * fifty thousand song album is one segment, and a hand-picked track is a segment
 * of size 1. Nothing here materializes a track; a row is resolved only when it
 * is about to play.
 *
 * Layout:
 * ```
 *   segments:  [ active ][ passive ]        // everything after the current row
 *                ^activeSize
 *   history:   [ already played ]
 *   current:   the track that is playing
 * ```
 * [activeSize] counts the leading rows the user queued. The rest is the autoplay
 * continuation of the tracklist. Only [snapshot] exposes the queue, and it does
 * so as two [LazyList]s that read their runs on demand.
 */
internal class QueueCore {

    private val segments = mutableListOf<QueueSegment>()
    private var activeSize = 0
    private var currentTrack: Track? = null
    private val history = ArrayDeque<Track>()
    private var trackList: TrackList = TrackList.Empty

    /** One entry per row ever asked for, so a row keeps its identity across edits. */
    private val entryCache = HashMap<RowKey, Entry<Track>>()
    private var nextOrigin = 1L

    /** The track that is playing, or the one that will when it is resolved. */
    val current: Track? get() = currentTrack

    val hasCurrent: Boolean get() = currentTrack != null

    val isEmpty: Boolean get() = currentTrack == null && segments.isEmpty()

    fun setTrackList(list: TrackList) {
        trackList = list
    }

    fun setCurrent(track: Track) {
        currentTrack = track
    }

    /**
     * Begins a tracklist at [index]. What the user already queued rides along
     * after the new current row; the rows before [index] are dropped because
     * they never played, and history is cleared. Returns the row to resolve.
     */
    fun start(list: LazyList<Track>, index: Int): Entry<Track>? {
        if (list.size <= 0) return null
        val from = index.coerceIn(0, list.size - 1)
        val kept = leadingSegments(activeSize)

        segments.clear()
        segments.addAll(kept)
        val tailStart = from + 1
        val tailSize = list.size - tailStart
        if (tailSize > 0) segments.add(RunSegment(nextOrigin++, list, tailStart, tailSize))
        activeSize = kept.sumOf { it.size }
        coalesce()

        history.clear()
        currentTrack = null
        return list[from]
    }

    /**
     * Queues [track] at the end of the user's rows. The track is already in
     * hand, so the segment it becomes never has to be read.
     */
    fun add(track: Track) {
        insertItemAt(activeSize, ResolvedSegment(nextOrigin++, track))
        activeSize++
    }

    /**
     * Steps to the next row, or null at the end of the queue. The row is returned
     * as an [Entry] and becomes current only once the caller resolves it.
     */
    fun advance(): Entry<Track>? {
        if (segments.isEmpty()) return null
        currentTrack?.let { history.addLast(it) }
        val entry = entryAt(0)
        removeFirst()
        if (activeSize > 0) activeSize--
        currentTrack = null
        return entry
    }

    /** Makes the head of the queue current without a tracklist behind it. */
    fun playHead(): Entry<Track>? {
        if (currentTrack != null || segments.isEmpty()) return null
        val entry = entryAt(0)
        removeFirst()
        if (activeSize > 0) activeSize--
        currentTrack = null
        return entry
    }

    /**
     * Steps back one row, if there is history. The row being left behind is
     * re-pinned into the queued section, so going back and then forward plays
     * the same track again instead of silently losing it.
     */
    fun back(): Back {
        val cur = currentTrack ?: return Back.None
        if (history.isEmpty()) return Back.Restart
        val previous = history.removeLast()
        insertItemAt(0, ResolvedSegment(nextOrigin++, cur))
        activeSize++
        currentTrack = previous
        return Back.Move(previous)
    }

    /**
     * Moves a queue row, in the interface's indices: the queue with the current
     * row left out. Crossing the queued/autoplay boundary moves the boundary
     * with it.
     */
    fun move(from: Int, to: Int) {
        val size = totalSize()
        if (from !in 0 until size || to !in 0 until size) return

        splitAt(from)
        splitAt(from + 1)
        val moved = removeItemAt(from)
        splitAt(to)
        insertItemAt(to, moved)
        coalesce()

        activeSize = when {
            from < activeSize && to >= activeSize -> activeSize - 1
            from >= activeSize && to < activeSize -> activeSize + 1
            else -> activeSize
        }
    }

    /** Drops a queue row by the interface's index. The current row is never one of them. */
    fun remove(index: Int) {
        if (index !in 0 until totalSize()) return
        splitAt(index)
        splitAt(index + 1)
        removeItemAt(index)
        coalesce()
        if (index < activeSize) activeSize--
    }

    fun clear() {
        segments.clear()
        activeSize = 0
        currentTrack = null
        history.clear()
        trackList = TrackList.Empty
        entryCache.clear()
    }

    /**
     * The queue as the interface hands it out: two immutable views over the same
     * short segment list. Building one copies segment references, never rows.
     */
    fun snapshot(): Queue {
        val snapshotSegments = segments.toList()
        val total = snapshotSegments.sumOf { it.size }
        val active = activeSize.coerceIn(0, total)
        return Queue(
            trackList = trackList,
            current = currentTrack,
            activeQueue = QueueLazyList(snapshotSegments, 0, active, entryCache),
            passiveQueue = QueueLazyList(snapshotSegments, active, total - active, entryCache),
        )
    }

    // --- Segment plumbing ---

    private fun totalSize(): Int = segments.sumOf { it.size }

    private fun entryAt(index: Int): Entry<Track> {
        val (_, segment, offset) = locate(segments, index)
        val key = segment.keyAt(offset)
        return entryCache.getOrPut(key) { segment.entry(offset) }
    }

    private fun removeFirst() {
        val first = segments.firstOrNull() ?: return
        if (first.size == 1) segments.removeAt(0) else segments[0] = first.sub(1, first.size - 1)
    }

    /** Inserts [segment] so that it starts at row [index]. */
    private fun insertItemAt(index: Int, segment: QueueSegment) {
        if (index >= totalSize()) {
            segments.add(segment)
            return
        }
        val (segmentIndex, _, offset) = locate(segments, index)
        require(offset == 0) { "no segment boundary at $index" }
        segments.add(segmentIndex, segment)
    }

    /** Makes sure a segment boundary exists at [index]. */
    private fun splitAt(index: Int) {
        if (index <= 0 || index >= totalSize()) return
        val (segmentIndex, segment, offset) = locate(segments, index)
        if (offset == 0) return
        segments[segmentIndex] = segment.sub(0, offset)
        segments.add(segmentIndex + 1, segment.sub(offset, segment.size - offset))
    }

    private fun removeItemAt(index: Int): QueueSegment {
        val (segmentIndex, segment, offset) = locate(segments, index)
        require(offset == 0 && segment.size == 1) { "item at $index is not a whole segment" }
        segments.removeAt(segmentIndex)
        return segment
    }

    private fun leadingSegments(count: Int): List<QueueSegment> {
        if (count <= 0) return emptyList()
        splitAt(count)
        val out = mutableListOf<QueueSegment>()
        var accumulated = 0
        for (segment in segments) {
            if (accumulated >= count) break
            out += segment
            accumulated += segment.size
        }
        return out
    }

    /**
     * Merges neighbours that are the same run of the same source, so moving a row
     * away and back does not leave the segment count creeping up.
     */
    private fun coalesce() {
        var i = 0
        while (i < segments.size - 1) {
            val a = segments[i] as? RunSegment
            val b = segments[i + 1] as? RunSegment
            if (a != null && b != null && a.origin == b.origin && a.start + a.size == b.start) {
                segments[i] = RunSegment(a.origin, a.source, a.start, a.size + b.size)
                segments.removeAt(i + 1)
            } else {
                i++
            }
        }
    }
}

/** How a queued row is told from every other one. */
private data class RowKey(val origin: Long, val index: Int)

/** A window into an immutable source list, or a single already-resolved track. */
private interface QueueSegment {
    val origin: Long
    val size: Int
    fun keyAt(offset: Int): RowKey
    fun entry(offset: Int): Entry<Track>
    fun sub(from: Int, count: Int): QueueSegment
}

private class RunSegment(
    override val origin: Long,
    val source: LazyList<Track>,
    val start: Int,
    override val size: Int,
) : QueueSegment {
    override fun keyAt(offset: Int): RowKey = RowKey(origin, start + offset)
    override fun entry(offset: Int): Entry<Track> = source[start + offset]
    override fun sub(from: Int, count: Int): QueueSegment =
        RunSegment(origin, source, start + from, count)
}

private class ResolvedSegment(override val origin: Long, val track: Track) : QueueSegment {
    private val resolvedEntry: Entry<Track> = object : Entry<Track> {
        override fun peek(): Track = track
        override fun observe(): Flow<Track?> = flowOf(track)
    }

    override val size: Int get() = 1
    override fun keyAt(offset: Int): RowKey = RowKey(origin, 0)
    override fun entry(offset: Int): Entry<Track> = resolvedEntry
    override fun sub(from: Int, count: Int): QueueSegment = this
}

/**
 * One of the queue's two halves. It is a window over the whole segment list, so
 * slicing is O(1) and a row is only looked up - and its entry only created -
 * when the caller asks for it by index.
 */
private class QueueLazyList(
    private val segments: List<QueueSegment>,
    private val from: Int,
    override val size: Int,
    private val cache: MutableMap<RowKey, Entry<Track>>,
) : LazyList<Track> {

    override fun get(index: Int): Entry<Track> {
        require(index in 0 until size) { "index $index out of bounds (size $size)" }
        val (_, segment, offset) = locate(segments, from + index)
        val key = segment.keyAt(offset)
        return cache.getOrPut(key) { segment.entry(offset) }
    }

    override fun slice(from: Int, count: Int): LazyList<Track> {
        val start = from.coerceIn(0, size)
        val length = count.coerceAtLeast(0).coerceAtMost(size - start)
        if (start == 0 && length == size) return this
        return QueueLazyList(segments, this.from + start, length, cache)
    }
}

private fun locate(segments: List<QueueSegment>, index: Int): Triple<Int, QueueSegment, Int> {
    var remaining = index
    segments.forEachIndexed { i, segment ->
        if (remaining < segment.size) return Triple(i, segment, remaining)
        remaining -= segment.size
    }
    throw IndexOutOfBoundsException("index $index is outside the queue")
}

/** What [QueueCore.back] found behind the current row. */
internal sealed interface Back {
    /** There is history: play [track] from the top. */
    data class Move(val track: Track) : Back

    /** This is the first track of the tracklist: play it again. */
    data object Restart : Back

    /** Nothing is playing. */
    data object None : Back
}
