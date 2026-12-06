/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The queue as immutable slice state: pure edit operations, index helpers and the lazy lists that expose the state as a Queue.
*/

package ch.vitomaiocchi.navidromeclient.player.queue

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice.QueueTrack
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice.TrackListSlice
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal data class QueueState(
    val slices: List<QueueSlice> = emptyList(),
    val activeSize: Int = 0,
    val trackList: TrackList = TrackList.Empty,
    val source: LazyList<Track>? = null,
    val current: Track? = null,
    val currentSlice: TrackListSlice? = null,
    val history: List<QueueSlice> = emptyList(),
    val revision: Long = 0,
)

internal const val HISTORY_LIMIT = 100

internal fun QueueSlice.itemCount(): Int = when (this) {
    is TrackListSlice -> (end - start).coerceAtLeast(0)
    is QueueTrack -> 1
}

internal fun List<QueueSlice>.itemCount(): Int {
    var total = 0
    for (slice in this) total += slice.itemCount()
    return total
}

internal fun List<QueueSlice>.splitAt(index: Int): List<QueueSlice> {
    if (index <= 0 || index >= itemCount()) return this
    var accumulated = 0
    val out = ArrayList<QueueSlice>(size + 1)
    for (slice in this) {
        val count = slice.itemCount()
        val end = accumulated + count
        if (accumulated < index && index < end) {
            if (slice is TrackListSlice) {
                val cut = slice.start + (index - accumulated)
                out += TrackListSlice(slice.start, cut)
                out += TrackListSlice(cut, slice.end)
            } else {
                out += slice
            }
        } else {
            out += slice
        }
        accumulated = end
    }
    return out
}

internal fun List<QueueSlice>.removeItemAt(index: Int): List<QueueSlice> {
    if (index < 0 || index >= itemCount()) return this
    val pieces = splitAt(index).splitAt(index + 1)
    var accumulated = 0
    val out = ArrayList<QueueSlice>(pieces.size)
    for (slice in pieces) {
        val count = slice.itemCount()
        if (accumulated != index) out += slice
        accumulated += count
    }
    return out
}

internal fun List<QueueSlice>.insertItemAt(index: Int, slice: QueueSlice): List<QueueSlice> {
    val total = itemCount()
    val at = index.coerceIn(0, total)
    if (at == total) return this + slice
    val pieces = splitAt(at)
    val out = ArrayList<QueueSlice>(pieces.size + 1)
    var accumulated = 0
    var inserted = false
    for (piece in pieces) {
        if (!inserted && accumulated == at) {
            out += slice
            inserted = true
        }
        out += piece
        accumulated += piece.itemCount()
    }
    if (!inserted) out += slice
    return out
}

internal fun List<QueueSlice>.normalized(): List<QueueSlice> {
    if (isEmpty()) return this
    val out = ArrayList<QueueSlice>(size)
    for (slice in this) {
        if (slice.itemCount() <= 0) continue
        val last = out.lastOrNull()
        if (last is TrackListSlice && slice is TrackListSlice && last.end == slice.start) {
            out[out.size - 1] = TrackListSlice(last.start, slice.end)
        } else {
            out += slice
        }
    }
    return out
}

internal fun List<QueueSlice>.prefix(count: Int): List<QueueSlice> {
    val limit = count.coerceIn(0, itemCount())
    if (limit == itemCount()) return this
    val pieces = splitAt(limit)
    var accumulated = 0
    val out = ArrayList<QueueSlice>()
    for (slice in pieces) {
        if (accumulated >= limit) break
        out += slice
        accumulated += slice.itemCount()
    }
    return out
}

internal fun List<QueueSlice>.dropPrefix(count: Int): List<QueueSlice> {
    val limit = count.coerceIn(0, itemCount())
    if (limit == 0) return this
    val pieces = splitAt(limit)
    var accumulated = 0
    val out = ArrayList<QueueSlice>()
    for (slice in pieces) {
        if (accumulated >= limit) out += slice
        accumulated += slice.itemCount()
    }
    return out
}

internal fun List<QueueSlice>.locate(index: Int): Pair<QueueSlice, Int>? {
    var accumulated = 0
    for (slice in this) {
        val count = slice.itemCount()
        if (index < accumulated + count) return slice to (index - accumulated)
        accumulated += count
    }
    return null
}

internal fun List<QueueSlice>.peekAt(index: Int, source: LazyList<Track>?): Track? {
    val (slice, offset) = locate(index) ?: return null
    return when (slice) {
        is QueueTrack -> slice.track
        is TrackListSlice -> {
            val position = slice.start + offset
            if (source == null || position < 0 || position >= source.size) null
            else source[position].peek()
        }
    }
}

internal fun QueueState.started(
    trackList: TrackList,
    source: LazyList<Track>,
    requested: Int,
    chosen: Int,
    track: Track,
): QueueState {
    val kept = slices.prefix(activeSize)
    val tail = ArrayList<QueueSlice>(2)
    if (chosen > requested) tail += TrackListSlice(requested, chosen)
    if (chosen + 1 < source.size) tail += TrackListSlice(chosen + 1, source.size)
    val next = (kept + tail).normalized()
    return copy(
        slices = next,
        activeSize = kept.itemCount().coerceIn(0, next.itemCount()),
        trackList = trackList,
        source = source,
        current = track,
        currentSlice = TrackListSlice(chosen, chosen + 1).takeIf { chosen in 0 until source.size },
        history = emptyList(),
        revision = revision + 1,
    )
}

internal fun QueueState.advanced(index: Int, track: Track): QueueState {
    val sourceSize = source?.size ?: 0
    val entered = slices.locate(index)?.let { (slice, offset) ->
        (slice as? TrackListSlice)?.let { TrackListSlice(it.start + offset, it.start + offset + 1) }
    }?.takeIf { it.start in 0 until sourceSize }
    val next = slices.removeItemAt(index).normalized()
    val active = if (index < activeSize) activeSize - 1 else activeSize
    val previous = current
    val nextHistory = if (previous == null) {
        history
    } else {
        val entry = currentSlice?.takeIf { it.start in 0 until sourceSize } ?: QueueTrack(previous)
        (history + entry).takeLast(HISTORY_LIMIT)
    }
    return copy(
        slices = next,
        activeSize = active.coerceIn(0, next.itemCount()),
        current = track,
        currentSlice = entered,
        history = nextHistory,
        revision = revision + 1,
    )
}

internal fun QueueState.retreated(track: Track): QueueState {
    val previous = current
    val slices = if (previous == null) {
        slices
    } else {
        slices.insertItemAt(0, QueueTrack(previous)).normalized()
    }
    val active = if (previous == null) activeSize else activeSize + 1
    return copy(
        slices = slices,
        activeSize = active.coerceIn(0, slices.itemCount()),
        current = track,
        currentSlice = history.lastOrNull() as? TrackListSlice,
        history = history.dropLast(1),
        revision = revision + 1,
    )
}

internal fun QueueState.added(track: Track): QueueState {
    val next = slices.insertItemAt(activeSize, QueueTrack(track)).normalized()
    return copy(
        slices = next,
        activeSize = (activeSize + 1).coerceIn(0, next.itemCount()),
        revision = revision + 1,
    )
}

internal fun QueueState.moved(from: Int, to: Int): QueueState {
    if (from == to) return this
    val total = slices.itemCount()
    if (from < 0 || from >= total || to < 0 || to >= total) return this
    val item = slices.locate(from)?.let { (slice, offset) ->
        when (slice) {
            is QueueTrack -> slice
            is TrackListSlice -> TrackListSlice(slice.start + offset, slice.start + offset + 1)
        }
    } ?: return this
    val inserted = slices.removeItemAt(from).insertItemAt(to, item).normalized()
    val active = when {
        from < activeSize && to >= activeSize -> activeSize - 1
        from >= activeSize && to < activeSize -> activeSize + 1
        else -> activeSize
    }
    return copy(
        slices = inserted,
        activeSize = active.coerceIn(0, inserted.itemCount()),
        revision = revision + 1,
    )
}

internal fun QueueState.removed(index: Int): QueueState {
    val total = slices.itemCount()
    if (index < 0 || index >= total) return this
    val next = slices.removeItemAt(index).normalized()
    val active = if (index < activeSize) activeSize - 1 else activeSize
    return copy(
        slices = next,
        activeSize = active.coerceIn(0, next.itemCount()),
        revision = revision + 1,
    )
}

internal fun QueueState.upcoming(): Int = slices.itemCount()

internal fun QueueState.toQueue(): Queue {
    val total = slices.itemCount()
    val active = activeSize.coerceIn(0, total)
    val snapshot = slices
    return Queue(
        trackList = trackList,
        current = current,
        activeQueue = SliceLazyList(snapshot, 0, active, source),
        passiveQueue = SliceLazyList(snapshot, active, total - active, source),
    )
}

internal class SliceLazyList(
    private val slices: List<QueueSlice>,
    private val from: Int,
    override val size: Int,
    private val source: LazyList<Track>?,
) : LazyList<Track> {

    private val starts: IntArray by lazy(LazyThreadSafetyMode.NONE) {
        val out = IntArray(slices.size + 1)
        var total = 0
        for (index in slices.indices) {
            out[index] = total
            total += slices[index].itemCount()
        }
        out[slices.size] = total
        out
    }

    private val trackEntries = ConcurrentHashMap<String, Entry<Track>>()

    override fun get(index: Int): Entry<Track> {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException("index $index out of bounds (size $size)")
        val absolute = from + index
        val position = sliceIndex(absolute)
        val slice = slices[position]
        val offset = absolute - starts[position]
        return when (slice) {
            is QueueTrack -> trackEntries.getOrPut(slice.track.id) { ConstantEntry(slice.track) }
            is TrackListSlice -> {
                val at = slice.start + offset
                val list = source
                if (list == null || at < 0 || at >= list.size) ConstantEntry(null) else list[at]
            }
        }
    }

    override fun slice(from: Int, count: Int): LazyList<Track> {
        val start = from.coerceIn(0, size)
        val length = count.coerceAtLeast(0).coerceAtMost(size - start)
        if (start == 0 && length == size) return this
        return SliceLazyList(slices, this.from + start, length, source)
    }

    private fun sliceIndex(index: Int): Int {
        var low = 0
        var high = slices.size - 1
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (starts[mid] <= index) low = mid else high = mid - 1
        }
        return low
    }

    private class ConstantEntry(private val track: Track?) : Entry<Track> {
        override fun peek(): Track? = track
        override fun observe(): Flow<Track?> = flowOf(track)
    }
}
