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
 *
 * A page that is not confirmed by the wire is re-dispatched whenever it is looked
 * at, even when it already holds disk rows: the rows are handed back at once, but
 * the server's copy is fetched in the background so the page ends up
 * network-sourced. A page the wire confirmed - or one it already failed to answer
 * - is left alone, so a completed scroll stays lazy and an offline read does not
 * hammer the network. The distinction matters for detail calls, whose rows are
 * the whole request rather than one page: [applyRemote] splits them across the
 * pages they cover.
 */
internal class PagedMemory<T : Any>(
    val key: String,
    private val scope: CoroutineScope,
    private val localPage: suspend (offset: Int, size: Int) -> List<T>,
    private val localSize: suspend () -> Int,
    private val remotePage: suspend (offset: Int, size: Int) -> RemotePage<T>?,
    private val storeLocal: suspend (List<T>) -> Unit,
    /**
     * Whether the wire answers for the *whole* request at offset 0 - an album's
     * tracklist, a playlist's entries - rather than one page at a time. A detail
     * source is re-read in full by [refresh], so a change below its first page is
     * visible there; a paged source re-reads only its head.
     */
    private val detail: Boolean = false,
    /**
     * Runs whenever the wire answered, whether or not that answer changed what the
     * cache holds. A detail call often carries more than the list it names - an
     * artist its row beside its albums - and that part must reach disk even when
     * the list is the one the cache already agrees with and no write would be made.
     */
    private val onRemote: suspend () -> Unit = {},
) {

    private val lock = Mutex()
    private val pages = HashMap<Int, Page<T>>()
    private var knownTotal: Int? = null

    /** Pages both sources failed to answer, so an offline scroll does not retry. */
    private val failed = HashSet<Int>()

    /** Pages the wire has no answer for at all, so they are not asked again. */
    private val resolved = HashSet<Int>()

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
            // A page that is not yet confirmed by the wire is re-dispatched even
            // when it already holds disk rows: the rows are handed back at once,
            // but the server's copy is fetched in the background so the page ends
            // up network-sourced. A page the wire confirmed - or one it already
            // failed to answer - is left alone, so scrolling stays lazy and an
            // offline read does not hammer the network.
            if (lock.withLock { needsFetch(page) }) load(page)
            page++
        }

        // The first page may have taught us the server's total, which the caller
        // did not know when it asked. Re-clamp, so a read past the end never
        // returns rows the wire never claimed to exist.
        val clampedEnd = lock.withLock { knownTotal?.let { minOf(end, it) } ?: end }
        if (clampedEnd <= offset) return emptyList()

        val out = ArrayList<T>(clampedEnd - offset)
        var fallback: List<T>? = null
        for (index in offset until clampedEnd) {
            val page = index / PAGE_SIZE
            val held = lock.withLock { pages[page] }
            if (held != null) {
                held.items.getOrNull(index - page * PAGE_SIZE)?.let { out += it }
                continue
            }
            val rows = fallback ?: localPage(offset, clampedEnd - offset).also { fallback = it }
            rows.getOrNull(index - offset)?.let { out += it }
        }
        return out
    }

    /** A page is fetched while the wire has not confirmed it and is still worth asking. */
    private fun needsFetch(page: Int): Boolean =
        page !in failed && page !in resolved && pages[page]?.remote != true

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
        // A refresh is fired from a flow's start, often while offline: an
        // unanswered call is a non-event, never an exception the caller must guard.
        val remote = runCatching { remotePage(0, PAGE_SIZE) }.getOrNull()
        val remoteItems = remote?.items ?: emptyList()
        val changed = lock.withLock {
            // The wire could not answer at all: keep every page we hold and only
            // forget the reads that failed, so the server is asked again next time.
            if (remote == null) {
                failed.clear()
                return@withLock false
            }
            val head = remote.items.take(PAGE_SIZE)
            val current = pages[0]
            // A known length that moved is a change even when the head page looks
            // identical - a row appended below the head, or a detail that shrank to
            // less than a page. Ignore the first time a length is learned.
            val totalChanged = remote.total != null && knownTotal != null && remote.total != knownTotal
            // A detail source re-reads its whole list, so an appended row, a change
            // anywhere below the head, or a row removed must count as a move.
            // A paged source re-reads only its head, so below the head it cannot
            // tell - and must not drop pages it did not re-read.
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
                // File the answer the same way a fetched one is: a detail call may
                // be longer than a page and must not live, unsplit, under page 0.
                fileLocked(0, remote)
            } else {
                pages[0] = (current ?: Page(head, local = true)).copy(remote = true)
                // A server that did not tell us the total must not erase one we
                // already knew; only a short page is itself proof of the length.
                val total = remote.total
                if (total != null) knownTotal = total
                else if (knownTotal == null && head.size < PAGE_SIZE) knownTotal = head.size
            }
            // A page the wire never confirmed and that holds nothing is only the
            // placeholder a failed read left behind: forget it so the next read
            // retries. A page with rows on disk is real cache, so it stays.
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
        // The list may be unchanged while the rest of the detail is not; the wire
        // answered, so its whole payload reaches disk either way.
        if (remote != null) runCatching { onRemote() }
    }

    /**
     * Whether the pages already held fail to reproduce [items] exactly - a page
     * missing, a row changed, or a page left over because the list shrank. Used by
     * a detail refresh, where the wire re-read the whole list and the cache must
     * agree with it before it can be called unchanged.
     */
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

    /**
     * Files a wire answer under the page(s) it covers. A paged request answers for
     * its own offset only, but a single detail call answers for the whole request:
     * its rows begin at [offset] and may span several pages, so they are split
     * across them here. Without this a detail longer than one page would answer its
     * first page and leave the rest to the disk - or worse, to a page the disk does
     * not have.
     */
    private suspend fun applyRemote(offset: Int, remote: RemotePage<T>) {
        val dirty = lock.withLock { fileLocked(offset, remote) }
        // The answer is written through as a whole, never chunk by chunk: a detail
        // call carries the entire request, and the store that records a playlist's
        // membership needs all of its entries in one call or it would keep only the
        // last page of them.
        if (dirty) storeLocal(remote.items)
    }

    /**
     * Splits a wire answer across the pages it covers, under the lock. A paged
     * request answers for its own offset only, but a single detail call answers for
     * the whole request: its rows begin at [offset] and may span several pages.
     * Returns whether anything the cache holds changed, so the caller can decide
     * whether to write the answer through.
     */
    private fun fileLocked(offset: Int, remote: RemotePage<T>): Boolean {
        remote.total?.let { knownTotal = it }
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
