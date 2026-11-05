/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The queue as plain data. It stores runs of a source list, resolves rows lazily and tracks the current track and history.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal class QueueCore {

    private var segments: MutableList<QueueSegment> = ArrayList()
    private var sharedSegments: List<QueueSegment>? = null
    private var activeSize = 0
    private var currentTrack: Track? = null
    private val history = ArrayDeque<Track>()
    private var trackList: TrackList = TrackList.Empty

    private val entryCache = ConcurrentHashMap<RowKey, Entry<Track>>()
    private var nextOrigin = 1L
    private var structure = 0
    private var prefixStructure = -1
    private var prefix = IntArray(0)
    private var version = 0L
    private var snapshotRevision = Long.MIN_VALUE
    private var snapshotCache: Queue? = null

    val current: Track? get() = currentTrack

    val revision: Long get() = version

    val hasCurrent: Boolean get() = currentTrack != null

    val isEmpty: Boolean get() = currentTrack == null && segments.isEmpty()

    fun setTrackList(list: TrackList) {
        trackList = list
        version++
    }

    fun trackList(): TrackList = trackList

    fun setCurrent(track: Track) {
        version++
        currentTrack = track
    }

    fun start(list: LazyList<Track>, index: Int): Entry<Track>? {
        unshare()
        version++
        if (list.size <= 0) return null
        val from = index.coerceIn(0, list.size - 1)
        val kept = leadingSegments(activeSize)

        segments.clear()
        segments.addAll(kept)
        val tailStart = from + 1
        val tailSize = list.size - tailStart
        if (tailSize > 0) segments.add(RunSegment(nextOrigin++, list, tailStart, tailSize))
        activeSize = kept.sumOf { it.size }
        changed()
        coalesce()

        entryCache.clear()
        history.clear()
        currentTrack = null
        return list[from]
    }

    fun stage(list: LazyList<Track>, index: Int): Entry<Track>? {
        unshare()
        version++
        if (list.size <= 0) return null
        val from = index.coerceIn(0, list.size - 1)
        val kept = leadingSegments(activeSize)

        segments.clear()
        segments.addAll(kept)
        val tailStart = from
        val tailSize = list.size - tailStart
        if (tailSize > 0) segments.add(RunSegment(nextOrigin++, list, tailStart, tailSize))
        activeSize = kept.sumOf { it.size }
        changed()
        coalesce()

        entryCache.clear()
        history.clear()
        currentTrack = null
        return list[from]
    }

    fun add(track: Track) {
        version++
        insertItemAt(activeSize, ResolvedSegment(nextOrigin++, track))
        activeSize++
    }

    fun advance(): Entry<Track>? {
        version++
        if (segments.isEmpty()) return null
        currentTrack?.let(::remember)
        val entry = entryAt(0)
        removeFirst()
        if (activeSize > 0) activeSize--
        currentTrack = null
        return entry
    }

    fun playHead(): Entry<Track>? {
        version++
        if (currentTrack != null || segments.isEmpty()) return null
        val entry = entryAt(0)
        removeFirst()
        if (activeSize > 0) activeSize--
        currentTrack = null
        return entry
    }

    fun peekHead(): Entry<Track>? {
        if (currentTrack != null || segments.isEmpty()) return null
        return entryAt(0)
    }

    fun peekNext(): Entry<Track>? = segments.firstOrNull()?.let { entryAt(0) }

    fun peekPrevious(): Track? = history.lastOrNull()

    fun export(): StoredQueue = StoredQueue(
        segments = segments.map { segment ->
            when (segment) {
                is RunSegment -> StoredSegment.Run(segment.start, segment.size)
                is ResolvedSegment -> StoredSegment.Item(segment.track)
                else -> error("unknown queue segment")
            }
        },
        activeSize = activeSize,
        current = currentTrack,
        history = history.toList(),
    )

    fun restore(stored: StoredQueue, source: LazyList<Track>?): Boolean {
        unshare()
        version++
        val restored = mutableListOf<QueueSegment>()
        for (segment in stored.segments) {
            when (segment) {
                is StoredSegment.Run -> {
                    if (source == null) continue
                    if (segment.start < 0 || segment.size <= 0) continue
                    if (segment.start + segment.size > source.size) continue
                    restored += RunSegment(nextOrigin++, source, segment.start, segment.size)
                }
                is StoredSegment.Item -> restored += ResolvedSegment(nextOrigin++, segment.track)
            }
        }
        if (restored.isEmpty() && stored.current == null) return false

        segments.clear()
        segments.addAll(restored)
        changed()
        coalesce()
        activeSize = stored.activeSize.coerceIn(0, totalSize())
        currentTrack = stored.current
        history.clear()
        stored.history.takeLast(HISTORY_LIMIT).forEach(history::addLast)
        entryCache.clear()
        return true
    }

    fun back(): Back {
        version++
        val cur = currentTrack ?: return Back.None
        if (history.isEmpty()) return Back.Restart
        val previous = history.removeLast()
        insertItemAt(0, ResolvedSegment(nextOrigin++, cur))
        activeSize++
        currentTrack = previous
        return Back.Move(previous)
    }

    fun move(from: Int, to: Int) {
        version++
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

    fun remove(index: Int) {
        version++
        if (index !in 0 until totalSize()) return
        splitAt(index)
        splitAt(index + 1)
        removeItemAt(index)
        coalesce()
        if (index < activeSize) activeSize--
    }

    fun clear() {
        unshare()
        version++
        changed()
        segments.clear()
        activeSize = 0
        currentTrack = null
        history.clear()
        trackList = TrackList.Empty
        entryCache.clear()
    }

    fun snapshot(): Queue {
        val current = version
        snapshotCache?.let { if (snapshotRevision == current) return it }
        val snapshotSegments = segments
        sharedSegments = snapshotSegments
        val total = snapshotSegments.sumOf { it.size }
        val active = activeSize.coerceIn(0, total)
        val queue = Queue(
            trackList = trackList,
            current = currentTrack,
            activeQueue = QueueLazyList(snapshotSegments, 0, active, entryCache),
            passiveQueue = QueueLazyList(snapshotSegments, active, total - active, entryCache),
        )
        snapshotCache = queue
        snapshotRevision = current
        return queue
    }

    private fun totalSize(): Int {
        val starts = starts()
        return starts[starts.size - 1]
    }

    private fun changed() {
        structure++
    }

    private fun unshare() {
        if (sharedSegments === segments) {
            segments = ArrayList(segments)
            sharedSegments = null
            prefixStructure = -1
        }
    }

    private fun starts(): IntArray {
        if (prefixStructure == structure) return prefix
        val out = IntArray(segments.size + 1)
        var total = 0
        for (index in segments.indices) {
            out[index] = total
            total += segments[index].size
        }
        out[segments.size] = total
        prefix = out
        prefixStructure = structure
        return out
    }

    private fun segmentIndex(index: Int): Int {
        val starts = starts()
        if (index < 0 || index >= starts[starts.size - 1]) {
            throw IndexOutOfBoundsException("index $index is outside the queue")
        }
        var low = 0
        var high = segments.size - 1
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (starts[mid] <= index) low = mid else high = mid - 1
        }
        return low
    }

    private fun remember(track: Track) {
        history.addLast(track)
        while (history.size > HISTORY_LIMIT) history.removeFirst()
    }

    private fun entryAt(index: Int): Entry<Track> {
        if (entryCache.size >= ENTRY_CACHE_LIMIT) entryCache.clear()
        val position = segmentIndex(index)
        val segment = segments[position]
        val offset = index - starts()[position]
        val key = segment.keyAt(offset)
        return entryCache.computeIfAbsent(key) { segment.entry(offset) }
    }

    private fun removeFirst() {
        unshare()
        val first = segments.firstOrNull() ?: return
        if (first.size == 1) segments.removeAt(0) else segments[0] = first.sub(1, first.size - 1)
        changed()
    }

    private fun insertItemAt(index: Int, segment: QueueSegment) {
        unshare()
        if (index >= totalSize()) {
            segments.add(segment)
            changed()
            return
        }
        require(index >= 0) { "negative queue index $index" }
        val position = segmentIndex(index)
        val existing = segments[position]
        val offset = index - starts()[position]
        if (offset == 0) {
            segments.add(position, segment)
        } else {
            segments[position] = existing.sub(0, offset)
            segments.add(position + 1, segment)
            segments.add(position + 2, existing.sub(offset, existing.size - offset))
        }
        changed()
    }

    private fun splitAt(index: Int) {
        unshare()
        if (index <= 0 || index >= totalSize()) return
        val position = segmentIndex(index)
        val segment = segments[position]
        val offset = index - starts()[position]
        if (offset == 0) return
        segments[position] = segment.sub(0, offset)
        segments.add(position + 1, segment.sub(offset, segment.size - offset))
        changed()
    }

    private fun removeItemAt(index: Int): QueueSegment {
        unshare()
        val position = segmentIndex(index)
        val segment = segments[position]
        require(index - starts()[position] == 0 && segment.size == 1) {
            "item at $index is not a whole segment"
        }
        segments.removeAt(position)
        changed()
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

    private fun coalesce() {
        unshare()
        var i = 0
        while (i < segments.size - 1) {
            val a = segments[i] as? RunSegment
            val b = segments[i + 1] as? RunSegment
            if (a != null && b != null && a.origin == b.origin && a.start + a.size == b.start) {
                segments[i] = RunSegment(a.origin, a.source, a.start, a.size + b.size)
                segments.removeAt(i + 1)
                changed()
            } else {
                i++
            }
        }
    }
}

private const val HISTORY_LIMIT = 200

private const val ENTRY_CACHE_LIMIT = 512

private data class RowKey(val origin: Long, val index: Int)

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

private class QueueLazyList(
    private val segments: List<QueueSegment>,
    private val from: Int,
    override val size: Int,
    private val cache: ConcurrentHashMap<RowKey, Entry<Track>>,
) : LazyList<Track> {

    private val starts: IntArray by lazy(LazyThreadSafetyMode.NONE) {
        val out = IntArray(segments.size + 1)
        var total = 0
        for (i in segments.indices) {
            out[i] = total
            total += segments[i].size
        }
        out[segments.size] = total
        out
    }

    override fun get(index: Int): Entry<Track> {
        require(index in 0 until size) { "index $index out of bounds (size $size)" }
        val absolute = from + index
        val segmentIndex = segmentIndex(absolute)
        val segment = segments[segmentIndex]
        val offset = absolute - starts[segmentIndex]
        val key = segment.keyAt(offset)
        if (cache.size >= ENTRY_CACHE_LIMIT) cache.clear()
        return cache.computeIfAbsent(key) { segment.entry(offset) }
    }

    private fun segmentIndex(index: Int): Int {
        var low = 0
        var high = segments.size - 1
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (starts[mid] <= index) low = mid else high = mid - 1
        }
        return low
    }

    override fun slice(from: Int, count: Int): LazyList<Track> {
        val start = from.coerceIn(0, size)
        val length = count.coerceAtLeast(0).coerceAtMost(size - start)
        if (start == 0 && length == size) return this
        return QueueLazyList(segments, this.from + start, length, cache)
    }
}

internal sealed interface Back {
    data class Move(val track: Track) : Back

    data object Restart : Back

    data object None : Back
}
