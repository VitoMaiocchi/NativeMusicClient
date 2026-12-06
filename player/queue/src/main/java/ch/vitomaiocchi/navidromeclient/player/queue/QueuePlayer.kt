/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The PlayerQueue implementation. It keeps the queue as slices, resolves tracks lazily through MediaLibrary, skips unavailable tracks while offline without consuming them, and debounces its own persistence.
*/

package ch.vitomaiocchi.navidromeclient.player.queue

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice.QueueTrack
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice.TrackListSlice
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class QueuePlayer(
    private val library: MediaLibrary,
    private val store: PlayerStore,
    private val scope: CoroutineScope,
    private val resolveDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PlayerQueue {

    private val lock = Any()

    private val generation = AtomicLong(0)

    private var state = QueueState()

    private var pendingWrite: QueueState? = null

    private var writeJob: Job? = null

    private val _queue = MutableStateFlow(state.toQueue())

    override val queue: StateFlow<Queue> = _queue.asStateFlow()

    init {
        scope.launch { restoreQueue() }
    }

    override fun play(trackList: TrackList, index: Int, offline: Boolean) {
        if (trackList == TrackList.Empty) return
        val token = bump()
        scope.launch {
            val source = fetch(trackList) ?: return@launch
            if (source.size <= 0) return@launch
            val requested = index.coerceIn(0, source.size - 1)
            val track = resolve(source, requested) ?: return@launch
            var chosen = requested
            var chosenTrack = track
            if (offline && !track.offline) {
                val playable = scan(source, requested + 1, token)
                if (playable != null) {
                    chosen = playable.first
                    chosenTrack = playable.second
                }
            }
            if (generation.get() != token) return@launch
            synchronized(lock) {
                if (generation.get() != token) return@launch
                apply(state.started(trackList, source, requested, chosen, chosenTrack))
            }
        }
    }

    override fun next(offline: Boolean) {
        val token = bump()
        val snapshot = synchronized(lock) { state }
        if (snapshot.upcoming() == 0) return
        val head = snapshot.slices.peekAt(0, snapshot.source)
        if (head != null && (!offline || head.offline)) {
            synchronized(lock) {
                if (generation.get() == token) apply(state.advanced(0, head))
            }
            return
        }
        scope.launch {
            val found = find(snapshot, 0, offline, token) ?: return@launch
            if (generation.get() != token) return@launch
            synchronized(lock) {
                if (generation.get() == token) apply(state.advanced(found.first, found.second))
            }
        }
    }

    override fun previous(offline: Boolean) {
        bump()
        synchronized(lock) {
            val last = state.history.lastOrNull() ?: return
            val track = when (last) {
                is QueueTrack -> last.track
                is TrackListSlice -> {
                    val source = state.source
                    if (source == null) null
                    else if (last.start < 0 || last.start >= source.size) null
                    else source[last.start].peek()
                }
            } ?: return
            if (offline && !track.offline) return
            apply(state.retreated(track))
        }
    }

    override fun move(from: Int, to: Int) {
        bump()
        synchronized(lock) { apply(state.moved(from, to)) }
    }

    override fun remove(index: Int) {
        bump()
        synchronized(lock) { apply(state.removed(index)) }
    }

    override fun add(track: Track) {
        bump()
        synchronized(lock) { apply(state.added(track)) }
    }

    private fun apply(next: QueueState, persist: Boolean = true) {
        if (next.revision == state.revision) return
        state = next
        _queue.value = next.toQueue()
        if (persist) scheduleWrite(next)
    }

    private fun scheduleWrite(next: QueueState) {
        pendingWrite = next
        if (writeJob?.isActive == true) return
        writeJob = scope.launch {
            while (true) {
                delay(WRITE_DEBOUNCE_MS)
                val snapshot = synchronized(lock) {
                    pendingWrite.also { pendingWrite = null }
                } ?: return@launch
                try {
                    store.saveQueue(snapshot.toPersisted())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Unit
                }
            }
        }
    }

    private suspend fun restoreQueue() {
        val persisted = try {
            store.loadQueue()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        val source = if (persisted.trackList == TrackList.Empty) {
            null
        } else {
            fetch(persisted.trackList)
        }
        synchronized(lock) {
            if (generation.get() != 0L) return
            val restored = restore(persisted, source) ?: return
            apply(restored, persist = false)
        }
    }

    private fun restore(persisted: PersistedQueue, source: LazyList<Track>?): QueueState? {
        fun valid(slice: QueueSlice): QueueSlice? = when (slice) {
            is QueueTrack -> slice
            is TrackListSlice -> {
                val list = source
                if (list == null) {
                    null
                } else {
                    val start = slice.start.coerceAtLeast(0)
                    val end = slice.end.coerceIn(start, list.size)
                    if (end > start) TrackListSlice(start, end) else null
                }
            }
        }

        val active = persisted.activeQueue.mapNotNull(::valid).normalized()
        val passive = persisted.passiveQueue.mapNotNull(::valid).normalized()
        val history = persisted.history.mapNotNull { it as? QueueTrack }.takeLast(HISTORY_LIMIT)
        if (active.isEmpty() && passive.isEmpty() && persisted.current == null) return null
        return QueueState(
            slices = (active + passive).normalized(),
            activeSize = active.itemCount(),
            trackList = persisted.trackList,
            source = source,
            current = persisted.current,
            history = history,
            revision = 1,
        )
    }

    private suspend fun fetch(trackList: TrackList): LazyList<Track>? = withContext(resolveDispatcher) {
        try {
            withTimeoutOrNull(LIST_TIMEOUT_MS) { library.getList(trackList).first() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun resolve(source: LazyList<Track>, index: Int): Track? {
        if (index < 0 || index >= source.size) return null
        val entry = source[index]
        entry.peek()?.let { return it }
        return withContext(resolveDispatcher) {
            try {
                withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { entry.observe().first { it != null } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    private suspend fun resolve(state: QueueState, index: Int): Track? {
        val (slice, offset) = state.slices.locate(index) ?: return null
        return when (slice) {
            is QueueTrack -> slice.track
            is TrackListSlice -> state.source?.let { resolve(it, slice.start + offset) }
        }
    }

    private suspend fun scan(source: LazyList<Track>, from: Int, token: Long): Pair<Int, Track>? =
        withContext(resolveDispatcher) {
            val limit = minOf(source.size, from + OFFLINE_SCAN_LIMIT)
            var index = from
            while (index < limit) {
                if (generation.get() != token) return@withContext null
                val track = resolve(source, index) ?: return@withContext null
                if (track.offline) return@withContext index to track
                index++
            }
            null
        }

    private suspend fun find(
        snapshot: QueueState,
        from: Int,
        offline: Boolean,
        token: Long,
    ): Pair<Int, Track>? = withContext(resolveDispatcher) {
        val limit = minOf(snapshot.upcoming(), from + OFFLINE_SCAN_LIMIT)
        var index = from
        while (index < limit) {
            if (generation.get() != token) return@withContext null
            val track = resolve(snapshot, index) ?: return@withContext null
            if (!offline || track.offline) return@withContext index to track
            index++
        }
        null
    }

    private fun bump(): Long = generation.incrementAndGet()

    private fun QueueState.toPersisted(): PersistedQueue = PersistedQueue(
        trackList = trackList,
        current = current,
        history = history,
        activeQueue = slices.prefix(activeSize),
        passiveQueue = slices.dropPrefix(activeSize),
    )

    private companion object {
        const val WRITE_DEBOUNCE_MS = 400L

        const val LIST_TIMEOUT_MS = 15_000L

        const val RESOLVE_TIMEOUT_MS = 4_000L

        const val OFFLINE_SCAN_LIMIT = 100
    }
}
