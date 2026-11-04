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
    private val pages = HashMap<Int, Page<T>>()
    @Volatile
    private var knownTotal: Int? = null
    private var advertisedTotal: Int? = null

    private val failed = HashSet<Int>()

    private val resolved = HashSet<Int>()

    private val inFlight = HashMap<Int, Deferred<Unit>>()

    private var refreshJob: Deferred<Unit>? = null

    private var localTotal: Int? = null

    private var localTotalAt = 0L

    private val signal = MutableStateFlow(0L)

    val version: StateFlow<Long> get() = signal

    suspend fun total(): Int = lock.withLock {
        knownTotal?.let {
            return@withLock it.also { total -> advertisedTotal = total }
        }
        val now = System.nanoTime()
        localTotal?.takeIf { now - localTotalAt < TOTAL_TTL_NS }?.let {
            return@withLock it.also { total -> advertisedTotal = total }
        }
        localSize().also {
            localTotal = it
            localTotalAt = now
            advertisedTotal = it
        }
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun read(offset: Int, size: Int): List<T> {
        if (offset < 0 || size <= 0) return emptyList()
        val end = lock.withLock {
            val requested = offset.toLong() + size
            val limit = knownTotal?.toLong()
            (if (limit != null) minOf(requested, limit) else requested)
                .coerceAtMost(Int.MAX_VALUE.toLong())
                .toInt()
        }
        if (end <= offset) return emptyList()

        val firstPage = offset / PAGE_SIZE
        val lastPage = (end - 1) / PAGE_SIZE
        for (page in firstPage..lastPage) {
            if (lock.withLock { needsFetch(page) }) load(page)
        }
        prefetch(lastPage + 1, end)

        val clampedEnd = lock.withLock { knownTotal?.let { minOf(end, it) } ?: end }
        if (clampedEnd <= offset) return emptyList()

        val out = ArrayList<T>(clampedEnd - offset)
        for (page in firstPage..lastPage) {
            val base = page * PAGE_SIZE
            val start = maxOf(offset, base)
            val stop = minOf(clampedEnd, base + PAGE_SIZE)
            if (start >= stop) continue
            val held = lock.withLock { pages[page] }
            if (held != null) {
                for (index in start until stop) {
                    held.items.getOrNull(index - base)?.let { out += it }
                }
            } else {
                val rows = localPage(start, stop - start)
                for (index in start until stop) {
                    rows.getOrNull(index - start)?.let { out += it }
                }
            }
        }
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
                pages.keys.filter { it != 0 }.forEach {
                    pages.remove(it)
                    resolved.remove(it)
                }
                fileLocked(0, remote)
            } else {
                pages[0] = (current ?: Page(head, local = true)).copy(remote = true)
                val total = remote.total
                if (total != null) knownTotal = total
                else if (knownTotal == null && head.size < PAGE_SIZE) knownTotal = head.size
                localTotal = null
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
            lock.withLock { inFlight.remove(page) }
        }
    }

    private suspend fun fetch(page: Int) {
        val offset = page * PAGE_SIZE
        coroutineScope {
            val fromLocal = async { runCatching { localPage(offset, PAGE_SIZE) } }
            val fromRemote = async { runCatching { remotePage(offset, PAGE_SIZE) } }

            fromLocal.await().getOrNull()?.let { items ->
                lock.withLock { if (pages[page] == null) pages[page] = Page(items, local = true) }
            }

            val answer = fromRemote.await()
            when {
                answer.isFailure -> lock.withLock { failed += page }
                answer.getOrNull() == null -> lock.withLock { resolved += page }
                else -> {
                    applyRemote(offset, answer.getOrNull()!!)
                    runCatching { onRemote() }
                }
            }
        }
    }

    private suspend fun applyRemote(offset: Int, remote: RemotePage<T>) {
        val dirty = lock.withLock { fileLocked(offset, remote) }
        if (dirty) storeLocal(remote.items)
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
