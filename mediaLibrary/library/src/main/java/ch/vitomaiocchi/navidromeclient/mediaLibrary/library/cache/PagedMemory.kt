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
 * while an identical one is left alone. [refresh] re-reads the head and only
 * disturbs the pages it has to.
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

    /**
     * Re-reads the head. The pages already held survive when the head comes back
     * unchanged, which is the common case and the reason a screen re-entered with
     * a warm cache costs one wire call and nothing else: no page is dropped, no
     * write is made, and no reader is woken. Only a head that actually moved drops
     * the pages below it - they have shifted with it - and re-emits. Empty pages
     * the wire never confirmed are forgotten too, so a read that failed while the
     * server was away is tried again once it answers.
     */
    suspend fun refresh() {
        val remote = remotePage(0, PAGE_SIZE)
        val changed = lock.withLock {
            val current = pages[0]
            val moved = current == null || current.items != remote.items
            if (moved) {
                pages.keys.filter { it != 0 }.forEach(pages::remove)
                pages[0] = Page(remote.items, remote = true)
            } else {
                pages[0] = current.copy(remote = true)
            }
            // A page the wire never confirmed and that holds nothing is only the
            // placeholder a failed read left behind: forget it so the next read
            // retries. A page with rows on disk is real cache, so it stays.
            pages.keys
                .filter { page -> !pages.getValue(page).remote && pages.getValue(page).items.isEmpty() }
                .forEach(pages::remove)
            failed.clear()
            // A server that did not tell us the total must not erase one we already
            // knew; only a short page is itself proof of the length.
            val total = remote.total
            if (total != null) knownTotal = total
            else if (knownTotal == null && remote.items.size < PAGE_SIZE) {
                knownTotal = remote.items.size
            }
            moved
        }
        if (changed) {
            storeLocal(remote.items)
            signal.update { it + 1 }
        }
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
