/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The in-memory cache for a paginated request. It fills pages from disk and the wire concurrently, tracks confirmation and emits updates.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val PAGE_SIZE = 200

private const val PREFETCH_ROWS = 20

private const val TOTAL_TTL_NS = 1_000_000_000L

internal class PagedMemory<T : Any>(
    val key: String,
    private val scope: CoroutineScope,
    private val localPage: suspend (offset: Int, size: Int) -> List<T>,
    private val localSize: suspend () -> Int,
    private val remotePage: suspend (offset: Int, size: Int) -> RemotePage<T>?,
    private val storeLocal: suspend (List<T>) -> Unit,
    private val detail: Boolean = false,
    private val onRemote: suspend () -> Unit = {},
) {

    private val lock = Mutex()
    private var refreshJob: Deferred<Unit>? = null

    private val pages = HashMap<Int, Page<T>>()
    @Volatile
    private var knownTotal: Int? = null
    private var advertisedTotal: Int? = null

    private var localTotal: Int? = null

    private var localTotalAt = 0L

    private val failed = HashSet<Int>()

    private val resolved = HashSet<Int>()

    private val inFlight = HashMap<Int, Deferred<Unit>>()

    @Volatile
    private var epoch = 0L

    private val signal = MutableStateFlow(0L)

    val version: StateFlow<Long> get() = signal

    suspend fun total(): Int {
        val now = System.nanoTime()
        val memo = lock.withLock {
            (knownTotal ?: localTotal?.takeIf { now - localTotalAt < TOTAL_TTL_NS })
                ?.also { advertisedTotal = it }
        }
        if (memo != null) return memo
        val size = localSize()
        return lock.withLock {
            (knownTotal ?: size).also {
                if (knownTotal == null) {
                    localTotal = size
                    localTotalAt = now
                }
                advertisedTotal = it
            }
        }
    }

    suspend fun itemAt(index: Int): T? {
        if (index < 0) return null
        val held = lock.withLock {
            pages[index / PAGE_SIZE]?.takeIf { it.remote }?.items?.getOrNull(index % PAGE_SIZE)
        }
        return held ?: read(index, 1).firstOrNull()
    }

    suspend fun read(offset: Int, size: Int): List<T> {
        if (offset < 0 || size <= 0) return emptyList()
        val end = lock.withLock { clampEnd(offset, size) }
        if (end <= offset) return emptyList()

        val firstPage = offset / PAGE_SIZE
        val lastPage = (end - 1) / PAGE_SIZE
        for (page in firstPage..lastPage) {
            if (lock.withLock { needsFetch(page) }) load(page)
        }
        prefetch(lastPage + 1, end)

        val clampedEnd = lock.withLock { clampEnd(offset, size) }
        if (clampedEnd <= offset) return emptyList()
        val held = lock.withLock { snapshot(offset, clampedEnd) }

        val out = ArrayList<T>(clampedEnd - offset)
        var fallback: List<T>? = null
        var index = offset
        while (index < clampedEnd) {
            val pageIndex = index / PAGE_SIZE
            val within = index - pageIndex * PAGE_SIZE
            val items = held[pageIndex]
            if (items != null && within < items.size) {
                val take = minOf(items.size - within, clampedEnd - index)
                out.addAll(items.subList(within, within + take))
                index += take
                continue
            }
            val rows = fallback ?: localPage(offset, clampedEnd - offset).also { fallback = it }
            rows.getOrNull(index - offset)?.let { out += it }
            index++
        }
        return out
    }

    private fun clampEnd(offset: Int, size: Int): Int {
        val requested = offset.toLong() + size
        val limit = knownTotal?.toLong()
        return (if (limit != null) minOf(requested, limit) else requested)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
    }

    private fun snapshot(offset: Int, end: Int): Map<Int, List<T>> {
        val first = offset / PAGE_SIZE
        val last = (end - 1) / PAGE_SIZE
        if (first == last) {
            val single = pages[first]?.items ?: return emptyMap()
            return mapOf(first to single)
        }
        val out = HashMap<Int, List<T>>(last - first + 1)
        for (index in first..last) pages[index]?.items?.let { out[index] = it }
        return out
    }

    private fun prefetch(page: Int, readEnd: Int) {
        val within = readEnd % PAGE_SIZE
        if (within != 0 && within < PAGE_SIZE - PREFETCH_ROWS) return
        val total = knownTotal
        if (total != null && page * PAGE_SIZE >= total) return
        scope.launch { runCatching { load(page) } }
    }

    private fun needsFetch(page: Int): Boolean =
        page !in failed && page !in resolved && pages[page]?.remote != true

    suspend fun refresh() {
        val job = lock.withLock {
            val running = refreshJob
            if (running != null && !running.isCompleted) running
            else scope.async { runRefresh() }.also { refreshJob = it }
        }
        job.await()
    }

    private suspend fun runRefresh() {
        val remote = runCatching { remotePage(0, PAGE_SIZE) }.getOrNull()
        val remoteItems = remote?.items ?: emptyList()
        val changed = lock.withLock {
            if (remote == null) {
                failed.clear()
                return@withLock false
            }
            val head = remote.items.take(PAGE_SIZE)
            val current = pages[0]
            val advertised = advertisedTotal ?: knownTotal
            val totalChanged = remote.total != null && advertised != null && remote.total != advertised
            val moved = when {
                totalChanged -> true
                detail -> differsFrom(remote.items)
                current == null -> true
                else -> current.items != head
            }
            if (moved) {
                pages.keys.filter { it != 0 }.forEach { pages.remove(it) }
                resolved.clear()
                inFlight.clear()
                epoch++
                fileLocked(0, remote)
            } else {
                pages[0] = (current ?: Page(head, local = true)).copy(remote = true)
                val total = remote.total
                if (total != null) {
                    knownTotal = total
                    localTotal = null
                } else if (knownTotal == null && head.size < PAGE_SIZE) knownTotal = head.size
            }
            pages.keys
                .filter { page -> !pages.getValue(page).remote && pages.getValue(page).items.isEmpty() }
                .forEach(pages::remove)
            failed.clear()
            moved
        }
        if (changed) {
            storeLocal(remoteItems)
            signal.update { it + 1 }
        }
        if (remote != null) runCatching { onRemote() }
    }

    private fun differsFrom(items: List<T>): Boolean {
        var page = 0
        var at = 0
        do {
            val chunk = items.subList(at, minOf(at + PAGE_SIZE, items.size))
            val held = pages[page]?.items ?: return true
            if (held != chunk) return true
            at += PAGE_SIZE
            page++
        } while (at < items.size)
        return pages.keys.any { it >= page }
    }

    private suspend fun load(page: Int) {
        val job: Deferred<Unit>? = lock.withLock {
            if (!needsFetch(page)) return@withLock null
            inFlight[page] ?: scope.async { fetch(page) }.also { inFlight[page] = it }
        }
        if (job == null) return
        try {
            job.await()
        } finally {
            lock.withLock { if (inFlight[page] === job) inFlight.remove(page) }
        }
    }

    private suspend fun fetch(page: Int) {
        val started = epoch
        val offset = page * PAGE_SIZE
        coroutineScope {
            val fromLocal = async { runCatching { localPage(offset, PAGE_SIZE) } }
            val fromRemote = async { runCatching { remotePage(offset, PAGE_SIZE) } }

            fromLocal.await().getOrNull()?.let { items ->
                lock.withLock {
                    if (epoch == started && pages[page] == null) pages[page] = Page(items, local = true)
                }
            }

            val answer = fromRemote.await()
            when {
                answer.isFailure -> lock.withLock { if (epoch == started) failed += page }
                answer.getOrNull() == null -> lock.withLock { if (epoch == started) resolved += page }
                else -> {
                    applyRemote(offset, answer.getOrNull()!!, started)
                    if (epoch == started) runCatching { onRemote() }
                }
            }
        }
    }

    private suspend fun applyRemote(offset: Int, remote: RemotePage<T>, started: Long) {
        var dirty = false
        val stale = lock.withLock {
            if (epoch != started) true
            else {
                dirty = fileLocked(offset, remote)
                false
            }
        }
        if (!stale && dirty) storeLocal(remote.items)
    }

    private fun fileLocked(offset: Int, remote: RemotePage<T>): Boolean {
        remote.total?.let {
            knownTotal = it
            localTotal = null
        }
        var page = offset / PAGE_SIZE
        if (remote.items.isEmpty()) {
            val current = pages[page]
            if (current != null && current.items.isEmpty() && current.remote) return false
            pages[page] = Page(emptyList(), remote = true)
            return true
        }
        var dirty = false
        var at = 0
        do {
            val chunk = remote.items.subList(at, minOf(at + PAGE_SIZE, remote.items.size)).toList()
            val current = pages[page]
            if (current == null || current.items != chunk) {
                pages[page] = Page(chunk, remote = true)
                dirty = true
            } else {
                pages[page] = current.copy(remote = true)
            }
            at += PAGE_SIZE
            page++
        } while (at < remote.items.size)
        return dirty
    }
}
