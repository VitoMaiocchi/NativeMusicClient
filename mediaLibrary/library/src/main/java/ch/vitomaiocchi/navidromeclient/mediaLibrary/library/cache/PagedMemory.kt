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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val PAGE_SIZE = 50

/**
 * The memory cache of one paginated request: a map of [Page]s keyed by page
 * number, filled from disk and from the wire at the same time.
 *
 * A miss dispatches both sources under one in-flight entry, so the same page is
 * never asked for twice. Whichever source answers first wins the empty slot; the
 * server's answer replaces a differing local page and is written through to disk,
 * while an identical one is left alone. [refresh] drops the lot.
 */
internal class PagedMemory<T : Any>(
    val key: String,
    private val scope: CoroutineScope,
    private val localPage: suspend (offset: Int, size: Int) -> List<T>,
    private val localSize: suspend () -> Int,
    private val remotePage: suspend (offset: Int, size: Int) -> RemotePage<T>,
    private val storeLocal: suspend (List<T>) -> Unit,
) {

    private val lock = Mutex()
    private val pages = HashMap<Int, Page<T>>()
    private var knownTotal: Int? = null

    /** Pages both sources failed to answer, so an offline scroll does not retry. */
    private val failed = HashSet<Int>()

    /** The dispatch already running for a page, so a second reader joins it. */
    private val inFlight = HashMap<Int, Deferred<Unit>>()

    private val signal = MutableStateFlow(0L)

    /** Advances when [refresh] rewrites the cache, so a live source re-reads. */
    val version: StateFlow<Long> get() = signal

    suspend fun total(): Int = lock.withLock { knownTotal ?: localSize() }

    suspend fun read(offset: Int, size: Int): List<T> {
        if (offset < 0 || size <= 0) return emptyList()
        val end = lock.withLock { knownTotal?.let { minOf(offset + size, it) } ?: (offset + size) }
        if (end <= offset) return emptyList()

        var page = offset / PAGE_SIZE
        val lastPage = (end - 1) / PAGE_SIZE
        while (page <= lastPage) {
            if (lock.withLock { pages[page] == null && page !in failed }) load(page)
            page++
        }

        val out = ArrayList<T>(end - offset)
        var fallback: List<T>? = null
        for (index in offset until end) {
            val page = index / PAGE_SIZE
            val held = lock.withLock { pages[page] }
            if (held != null) {
                held.items.getOrNull(index - page * PAGE_SIZE)?.let { out += it }
                continue
            }
            val rows = fallback ?: localPage(offset, end - offset).also { fallback = it }
            rows.getOrNull(index - offset)?.let { out += it }
        }
        return out
    }

    suspend fun refresh() {
        val remote = remotePage(0, PAGE_SIZE)
        lock.withLock {
            pages.clear()
            failed.clear()
            pages[0] = Page(remote.items, remote = true)
            knownTotal = remote.total ?: remote.items.size.takeIf { it < PAGE_SIZE }
        }
        storeLocal(remote.items)
        signal.update { it + 1 }
    }

    private suspend fun load(page: Int) {
        val job: Deferred<Unit>? = lock.withLock {
            if (pages[page] != null || page in failed) return@withLock null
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
            applyRemote(page, fromRemote.await().getOrNull())
        }
    }

    private suspend fun applyRemote(page: Int, remote: RemotePage<T>?) {
        if (remote == null) {
            lock.withLock { if (pages[page] == null) failed += page }
            return
        }
        var store = false
        lock.withLock {
            val current = pages[page]
            if (current == null || current.items != remote.items) {
                pages[page] = Page(remote.items, remote = true)
                store = true
            } else {
                pages[page] = current.copy(remote = true)
            }
            remote.total?.let { knownTotal = it }
        }
        if (store) storeLocal(remote.items)
    }
}
