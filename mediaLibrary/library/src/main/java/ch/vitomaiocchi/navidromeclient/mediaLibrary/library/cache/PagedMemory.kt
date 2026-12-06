/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The in-memory cache for a paginated request. It fills pages from disk and the wire concurrently, serves one shared request per page, cancels requests nobody waits for and emits updates.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val PAGE_SIZE = 50

private const val TOTAL_TTL_NS = 1_000_000_000L
private const val REFRESH_INTERVAL_NS = 5_000_000_000L
private const val MAX_CACHED_PAGES = 64
private const val MAX_BACKGROUND_FETCHES = 4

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

    private var refreshRequest: Request? = null

    private val pages = object : LinkedHashMap<Int, Page<T>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Page<T>>?): Boolean =
            size > MAX_CACHED_PAGES
    }

    @Volatile
    private var view: Map<Int, Page<T>> = emptyMap()

    @Volatile
    private var knownTotal: Int? = null

    private var advertisedTotal: Int? = null
    private var localTotal: Int? = null
    private var localTotalAt = 0L

    private val failed = HashSet<Int>()
    private val resolved = HashSet<Int>()
    private val inFlight = HashMap<Int, Request>()
    private val background = HashSet<Int>()

    @Volatile
    private var refreshedAt = 0L

    @Volatile
    private var epoch = 0L

    private val signal = MutableStateFlow(0L)

    val version: StateFlow<Long> get() = signal

    private class Request(val deferred: Deferred<Unit>) {
        var refs = 0
    }

    fun knownTotal(): Int? = knownTotal

    fun peek(index: Int): T? {
        if (index < 0) return null
        val total = knownTotal
        if (total != null && index >= total) return null
        return view[index / PAGE_SIZE]?.items?.getOrNull(index % PAGE_SIZE)
    }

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
        peek(index)?.let { return it }
        awaitPage(index)
        return peek(index)
    }

    suspend fun read(offset: Int, size: Int): List<T> {
        if (offset < 0 || size <= 0) return emptyList()
        val end = lock.withLock { clampEnd(offset, size) }
        if (end <= offset) return emptyList()

        for (page in offset / PAGE_SIZE..(end - 1) / PAGE_SIZE) {
            val limit = knownTotal
            if (limit != null && page * PAGE_SIZE >= limit) break
            awaitPage(page * PAGE_SIZE)
        }

        val held = view
        val clampedEnd = lock.withLock { clampEnd(offset, size) }
        if (clampedEnd <= offset) return emptyList()

        val out = ArrayList<T>(clampedEnd - offset)
        var fallback: List<T>? = null
        var index = offset
        while (index < clampedEnd) {
            val pageIndex = index / PAGE_SIZE
            val within = index - pageIndex * PAGE_SIZE
            val items = held[pageIndex]?.items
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

    suspend fun refresh(force: Boolean = false) {
        val now = System.nanoTime()
        if (!force && now - refreshedAt < REFRESH_INTERVAL_NS) return
        refreshedAt = now
        while (true) {
            val request = lock.withLock {
                val held = refreshRequest
                if (held != null && !held.deferred.isCompleted) {
                    held.refs++
                    held
                } else {
                    Request(scope.async { runRefresh() }).also {
                        it.refs = 1
                        refreshRequest = it
                    }
                }
            }
            try {
                request.deferred.await()
                return
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
            } finally {
                releaseRefresh(request)
            }
        }
    }

    private fun clampEnd(offset: Int, size: Int): Int {
        val requested = offset.toLong() + size
        val limit = knownTotal?.toLong()
        return (if (limit != null) minOf(requested, limit) else requested)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
    }

    private suspend fun awaitPage(index: Int) {
        if (index < 0) return
        val page = index / PAGE_SIZE
        while (true) {
            val request = lock.withLock {
                val held = pages[page]
                if (held != null) {
                    scheduleRemoteLocked(page)
                    return
                }
                val running = inFlight[page]
                if (running != null) {
                    running.refs++
                    running
                } else {
                    Request(scope.async { fetchLocal(page) }).also {
                        it.refs = 1
                        inFlight[page] = it
                    }
                }
            }
            try {
                request.deferred.await()
                lock.withLock { scheduleRemoteLocked(page) }
                return
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
            } finally {
                releasePage(page, request)
            }
        }
    }

    private fun scheduleRemoteLocked(page: Int) {
        if (!needsRemote(page) || !background.add(page)) return
        if (background.size > MAX_BACKGROUND_FETCHES) {
            background.remove(page)
            return
        }
        scope.launch {
            try {
                fetchRemote(page)
            } finally {
                lock.withLock { background.remove(page) }
            }
        }
    }

    private suspend fun releasePage(page: Int, request: Request) {
        val cancelled = withContext(NonCancellable) {
            lock.withLock {
                request.refs--
                if (request.refs > 0) return@withLock false
                if (inFlight[page] === request) inFlight.remove(page)
                true
            }
        }
        if (cancelled) request.deferred.cancel()
    }

    private suspend fun releaseRefresh(request: Request) {
        val cancelled = withContext(NonCancellable) {
            lock.withLock {
                request.refs--
                if (request.refs > 0) return@withLock false
                if (refreshRequest === request) refreshRequest = null
                true
            }
        }
        if (cancelled) request.deferred.cancel()
    }

    private fun needsRemote(page: Int): Boolean =
        page !in failed && page !in resolved && pages[page]?.remote != true

    private fun publishLocked() {
        view = HashMap(pages)
    }

    private suspend fun runRefresh() {
        val remote = attempt { remotePage(0, PAGE_SIZE) }.getOrNull()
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
                background.clear()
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
            pages.entries
                .filter { (_, page) -> !page.remote && page.items.isEmpty() }
                .map { it.key }
                .forEach(pages::remove)
            failed.clear()
            publishLocked()
            moved
        }
        if (changed) {
            storeLocal(remoteItems)
            signal.update { it + 1 }
        }
        if (remote != null) attempt { onRemote() }
    }

    private suspend fun <R> attempt(block: suspend () -> R): Result<R> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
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

    private suspend fun fetchLocal(page: Int) {
        val started = epoch
        val items = attempt { localPage(page * PAGE_SIZE, PAGE_SIZE) }.getOrNull() ?: return
        lock.withLock {
            if (epoch == started && pages[page] == null) {
                pages[page] = Page(items, local = true)
                publishLocked()
            }
        }
    }

    private suspend fun fetchRemote(page: Int) {
        val started = epoch
        val offset = page * PAGE_SIZE
        val answer = attempt { remotePage(offset, PAGE_SIZE) }
        when {
            answer.isFailure -> lock.withLock {
                if (epoch == started) failed += page
            }

            answer.getOrNull() == null -> lock.withLock {
                if (epoch == started) resolved += page
            }

            else -> {
                applyRemote(offset, answer.getOrNull()!!, started)
                if (epoch == started) attempt { onRemote() }
            }
        }
    }

    private suspend fun applyRemote(offset: Int, remote: RemotePage<T>, started: Long) {
        var dirty = false
        val stale = lock.withLock {
            if (epoch != started) true
            else {
                dirty = fileLocked(offset, remote)
                publishLocked()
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
            val chunk = remote.items.subList(at, minOf(at + PAGE_SIZE, remote.items.size))
            val current = pages[page]
            if (current == null || current.items != chunk) {
                pages[page] = Page(chunk.toList(), remote = true)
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
