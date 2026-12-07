/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Pure PlayerQueue implementation: active queue, frozen passive window and a small history.
*/

package ch.vitomaiocchi.navidromeclient.player.queue

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.QueueItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue

class WindowPlayerQueue() : PlayerQueue {
    private data class HistoryEntry(val item: QueueItem, val fromActive: Boolean)

    private var nextUid: Long = 1
    private var context: TrackList = TrackList.Empty
    private var contextNextIndex: Int = 0
    private var contextAnchorId: String? = null
    private var hasMore: Boolean = false
    private var current: QueueItem? = null
    private var currentFromActive: Boolean = false
    private val active = ArrayList<QueueItem>()
    private val passive = ArrayList<QueueItem>()
    private val history = ArrayDeque<HistoryEntry>()
    private var cachedQueue: Queue? = null

    override val queue: Queue
        get() = cachedQueue ?: Queue(
            context = context,
            current = current,
            active = active.toList(),
            passive = passive.toList(),
            passiveHasMore = hasMore,
        ).also { cachedQueue = it }

    private fun invalidate() {
        cachedQueue = null
    }

    private fun newItem(track: Track): QueueItem = QueueItem(nextUid++, track)

    private fun pushHistory(item: QueueItem, fromActive: Boolean) {
        history.addLast(HistoryEntry(item, fromActive))
        if (history.size > 50) history.removeFirst()
    }

    override fun play(
        context: TrackList,
        startIndex: Int,
        start: Track,
        upcoming: List<Track>,
        hasMore: Boolean,
    ) {
        current?.let { pushHistory(it, currentFromActive) }
        this.context = context
        current = newItem(start)
        currentFromActive = false
        passive.clear()
        upcoming.forEach { passive.add(newItem(it)) }
        this.contextNextIndex = startIndex + 1 + upcoming.size
        this.contextAnchorId = (upcoming.lastOrNull() ?: start).id
        this.hasMore = hasMore
        invalidate()
    }

    override fun add(track: Track) {
        val item = newItem(track)
        if (current == null) {
            current = item
            currentFromActive = true
        } else {
            active.add(item)
        }
        invalidate()
    }

    override fun move(uid: Long, active: Boolean, after: Long?) {
        val targetList = if (active) this.active else passive
        val sourceIndex = this.active.indexOfFirst { it.uid == uid }
        val sourceList: ArrayList<QueueItem>
        val index: Int
        if (sourceIndex >= 0) {
            sourceList = this.active
            index = sourceIndex
        } else {
            val passiveIndex = passive.indexOfFirst { it.uid == uid }
            if (passiveIndex < 0) return
            sourceList = passive
            index = passiveIndex
        }

        val targetIndex = if (after == null) {
            0
        } else {
            val afterIndex = targetList.indexOfFirst { it.uid == after }
            if (afterIndex < 0) return
            afterIndex + 1
        }

        val item = sourceList.removeAt(index)
        var insertion = targetIndex
        if (sourceList === targetList && index < insertion) insertion--
        targetList.add(insertion, item)
        invalidate()
    }

    override fun remove(uid: Long) {
        val activeIndex = active.indexOfFirst { it.uid == uid }
        if (activeIndex >= 0) {
            active.removeAt(activeIndex)
            invalidate()
            return
        }
        val passiveIndex = passive.indexOfFirst { it.uid == uid }
        if (passiveIndex >= 0) {
            passive.removeAt(passiveIndex)
            invalidate()
        }
    }

    override fun skipTo(uid: Long): Boolean {
        val activeIndex = active.indexOfFirst { it.uid == uid }
        if (activeIndex >= 0) {
            current?.let { pushHistory(it, currentFromActive) }
            repeat(activeIndex) { active.removeAt(0) }
            current = active.removeAt(0)
            currentFromActive = true
            invalidate()
            return true
        }
        val passiveIndex = passive.indexOfFirst { it.uid == uid }
        if (passiveIndex >= 0) {
            current?.let { pushHistory(it, currentFromActive) }
            repeat(passiveIndex) { passive.removeAt(0) }
            current = passive.removeAt(0)
            currentFromActive = false
            invalidate()
            return true
        }
        return false
    }

    override fun advance(isPlayable: (Track) -> Boolean): Boolean {
        val activeIndex = active.indexOfFirst { isPlayable(it.track) }
        if (activeIndex >= 0) {
            val item = active.removeAt(activeIndex)
            current?.let { pushHistory(it, currentFromActive) }
            current = item
            currentFromActive = true
            invalidate()
            return true
        }
        val passiveIndex = passive.indexOfFirst { isPlayable(it.track) }
        if (passiveIndex >= 0) {
            val item = passive.removeAt(passiveIndex)
            current?.let { pushHistory(it, currentFromActive) }
            current = item
            currentFromActive = false
            invalidate()
            return true
        }
        return false
    }

    override fun previous(): Boolean {
        if (history.isEmpty()) return false
        current?.let { item ->
            if (currentFromActive) active.add(0, item) else passive.add(0, item)
        }
        val entry = history.removeLast()
        current = entry.item
        currentFromActive = entry.fromActive
        invalidate()
        return true
    }

    override val contextNext: Int
        get() = contextNextIndex

    override val contextAnchor: String?
        get() = contextAnchorId

    override fun appendContext(tracks: List<Track>, hasMore: Boolean) {
        tracks.forEach { passive.add(newItem(it)) }
        contextNextIndex += tracks.size
        contextAnchorId = tracks.lastOrNull()?.id ?: contextAnchorId
        if (tracks.isNotEmpty() || hasMore != this.hasMore) {
            this.hasMore = hasMore
            invalidate()
        }
    }

    override fun upcoming(count: Int, isPlayable: (Track) -> Boolean): List<QueueItem> {
        val result = ArrayList<QueueItem>(count.coerceAtLeast(0))
        for (item in active) {
            if (result.size >= count) return result
            if (isPlayable(item.track)) result.add(item)
        }
        for (item in passive) {
            if (result.size >= count) return result
            if (isPlayable(item.track)) result.add(item)
        }
        return result
    }

    override fun save(): PersistedQueue = PersistedQueue(
        context = context,
        contextNext = contextNextIndex,
        contextAnchor = contextAnchorId,
        contextHasMore = hasMore,
        history = history.map { it.item },
        current = current,
        active = active.toList(),
        passive = passive.toList(),
        nextUid = nextUid,
    )

    override fun restore(saved: PersistedQueue) {
        context = saved.context
        contextNextIndex = saved.contextNext
        contextAnchorId = saved.contextAnchor
        hasMore = saved.contextHasMore
        current = saved.current
        currentFromActive = false
        active.clear()
        active.addAll(saved.active)
        passive.clear()
        passive.addAll(saved.passive)
        history.clear()
        saved.history.takeLast(50).forEach { history.addLast(HistoryEntry(it, false)) }
        nextUid = saved.nextUid
        invalidate()
    }
}
