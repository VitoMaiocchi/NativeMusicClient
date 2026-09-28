package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.TrackListItem

/**
 * The queue, as plain data. This is the whole of the player's bookkeeping: a
 * flat list of rows, one pointer at the row that is playing, and how many rows
 * behind the pointer the user queued.
 *
 * Keeping history in the same list is what lets [back] walk to the track that
 * actually played before this one. It never reads a row: rows are
 * [TrackListItem]s, resolved to a Track only by the caller, and only for the row
 * that has to play. Nothing here can turn into a scan of a ten thousand row
 * tracklist.
 *
 * Layout:
 * ```
 *   entries:  [ played ] [ current ] [ active ] [ passive ]
 *                          ^currentIndex
 * ```
 * [activeSize] counts the rows just after the pointer - the rows the user
 * queued. Everything under them is autoplay.
 */
internal class QueueCore {

    private val entries = mutableListOf<TrackListItem>()
    private var currentIndex = -1
    private var activeSize = 0
    private var trackList: TrackList = TrackList.Empty

    /** The row that is playing, or the row that will when [playHead] is called. */
    val current: TrackListItem?
        get() = entries.getOrNull(currentIndex)

    val hasCurrent: Boolean
        get() = currentIndex in entries.indices

    val isEmpty: Boolean
        get() = entries.isEmpty()

    /** The queued rows, in play order, copied so a snapshot outlives the next edit. */
    val activeQueue: List<TrackListItem>
        get() {
            val start = (currentIndex + 1).coerceAtLeast(0)
            val end = (start + activeSize).coerceAtMost(entries.size)
            return if (start >= end) emptyList() else entries.subList(start, end).toList()
        }

    /**
     * The queue as the interface hands it out. This copies row references, never
     * rows: it is the one shape the ui is promised, and it stays cheap even when
     * the passive tail is the whole library.
     */
    fun snapshot(): Queue = Queue(
        current = current,
        activeQueue = activeQueue,
        passiveQueue = passiveQueue(),
        trackList = trackList,
    )

    private fun passiveQueue(): List<TrackListItem> {
        val start = (currentIndex + 1 + activeSize).coerceAtLeast(0)
        return if (start >= entries.size) emptyList() else entries.subList(start, entries.size).toList()
    }

    /**
     * Begins [items] at [index]. What was already queued ([kept]) rides along
     * after the new current row, because the user's queue is theirs and survives
     * a new tracklist; the rows before [index] are dropped - they never played.
     * History is cleared: [back] walks this tracklist only.
     */
    fun start(items: List<TrackListItem>, index: Int, kept: List<TrackListItem>): TrackListItem? {
        if (items.isEmpty()) return null
        val from = index.coerceIn(0, items.lastIndex)
        val picked = items[from]
        entries.clear()
        entries.add(picked)
        entries.addAll(kept)
        entries.addAll(items.subList(from + 1, items.size))
        currentIndex = 0
        activeSize = kept.size
        return picked
    }

    fun setTrackList(list: TrackList) {
        trackList = list
    }

    /**
     * Steps to the next row, or null at the end of the queue. Moving consumes a
     * queued row if one is next, so the queued section never grows on its own.
     */
    fun advance(): TrackListItem? {
        if (currentIndex < 0) return null
        val next = currentIndex + 1
        if (next >= entries.size) return null
        currentIndex = next
        if (activeSize > 0) activeSize--
        return entries[currentIndex]
    }

    /**
     * Steps back one row, if there is history. The row being left behind is
     * re-pinned into the queued section, so going back and then forward plays
     * the same track again instead of silently losing it.
     */
    fun back(): Back {
        if (currentIndex < 0) return Back.None
        if (currentIndex == 0) return Back.Restart
        currentIndex--
        activeSize++
        return Back.Move(entries[currentIndex])
    }

    /**
     * Makes the head of the queue current without a tracklist behind it. This is
     * how the first of the user's queued rows starts when nothing is playing.
     */
    fun playHead(): TrackListItem? {
        if (currentIndex >= 0 || entries.isEmpty()) return null
        currentIndex = 0
        if (activeSize > 0) activeSize--
        return entries[0]
    }

    /**
     * Queues [item]. With a track playing it goes at the back of the queued
     * section, where the user put it; with nothing playing it goes after the rows
     * already waiting, so the order the user queued them in is the order they play.
     */
    fun add(item: TrackListItem) {
        val at = if (currentIndex < 0) entries.size else currentIndex + 1 + activeSize
        entries.add(at, item)
        activeSize++
    }

    /**
     * Moves a queued or autoplay row, in the interface's indices - the queue
     * with the current row left out. Crossing the queued/autoplay boundary
     * moves the boundary with it, so a row dragged into the queued section
     * stays there.
     */
    fun move(from: Int, to: Int) {
        val offset = (currentIndex + 1).coerceAtLeast(0)
        val size = entries.size - offset
        if (from !in 0 until size || to !in 0 until size) return

        val moved = entries.removeAt(offset + from)
        entries.add(offset + to, moved)
        activeSize = when {
            from < activeSize && to >= activeSize -> activeSize - 1
            from >= activeSize && to < activeSize -> activeSize + 1
            else -> activeSize
        }
    }

    /** Drops a queue row by the interface's index. The current row is never one of them. */
    fun remove(index: Int) {
        val offset = (currentIndex + 1).coerceAtLeast(0)
        val size = entries.size - offset
        if (index !in 0 until size) return

        entries.removeAt(offset + index)
        if (index < activeSize) activeSize--
    }

    fun clear() {
        entries.clear()
        currentIndex = -1
        activeSize = 0
        trackList = TrackList.Empty
    }
}

/** What [QueueCore.back] found behind the current row. */
internal sealed interface Back {
    /** There is history: play [item] from the top. */
    data class Move(val item: TrackListItem) : Back

    /** This is the first track of the tracklist: play it again. */
    data object Restart : Back

    /** Nothing is playing. */
    data object None : Back
}
