package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.withLock

/**
 * A [PagedCollection] that fetches through [fetchPage] and stores through
 * [storePage], neither of which knows about the other. [readPage] answers from the
 * cache a page at a time, so a read that the network cannot cover costs one page
 * of disk rather than the whole list.
 */
internal class ScopedCollection<T : Any>(
    override val key: String,
    private val fetchPage: suspend (offset: Int, size: Int) -> Page<T>,
    private val storePage: suspend (Page<T>) -> Unit,
    private val readPage: suspend (offset: Int, size: Int) -> List<T>,
    private val readSize: suspend () -> Int,
) : PagedCollection<T> {

    private val state = ScopeSignals.of(key)

    override val version: StateFlow<Long> get() = state.version

    override suspend fun total(): Int = state.lock.withLock { state.total ?: readSize() }

    override suspend fun window(offset: Int, size: Int): List<T> {
        if (offset < 0 || size <= 0) return emptyList()
        var failure: Throwable? = null
        val slice = state.lock.withLock {
            val known = state.total
            val end = if (known != null) minOf(offset + size, known) else offset + size
            if (end <= offset) return@withLock emptyList()
            failure = fetchMissing(offset, end)
            slice(offset, end)
        }
        // A page that could not be fetched is only an error when there was
        // nothing cached to fall back on; otherwise the cached part is served.
        if (slice.isEmpty() && failure != null) throw failure!!
        return slice
    }

    override suspend fun refresh() {
        state.lock.withLock {
            val page = fetchPage(0, PAGE_SIZE)
            storePage(page)
            val total = page.total
                ?: state.total
                ?: if (page.items.size < PAGE_SIZE) page.items.size else readSize()
            state.total = total
            // The cached order was rewritten, so every page behind the head is
            // stale: forget them and let a later read fetch them again.
            state.pages.clear()
            state.pages[0] = page.items
            state.failedPages.clear()
        }
        ScopeSignals.bump(key)
    }

    /**
     * Fetches the page-aligned slices covering [offset, end) that are not held
     * yet. Returns the first failure, or null when the range is covered (or the
     * server's data ended before it).
     */
    private suspend fun fetchMissing(offset: Int, end: Int): Throwable? {
        var start = (offset / PAGE_SIZE) * PAGE_SIZE
        while (start < end) {
            val known = state.total
            if (known != null && start >= known) return null
            val page = start / PAGE_SIZE
            if (state.pages[page] == null) {
                if (page in state.failedPages) return null
                val fetched = try {
                    fetchPage(start, PAGE_SIZE)
                } catch (e: Exception) {
                    state.failedPages += page
                    return e
                }
                state.pages[page] = fetched.items
                storePage(fetched)
                fetched.total?.let { state.total = it }
                if (fetched.items.size < PAGE_SIZE) return null
            }
            start += PAGE_SIZE
        }
        return null
    }

    /**
     * The rows at [offset, end). A page the server handed over is read straight
     * from what it sent, in its order. A page it could not answer falls back to
     * the cached rows, read from disk a page at a time, so an offline scroll
     * still shows what the cache holds rather than nothing.
     */
    private suspend fun slice(offset: Int, end: Int): List<T> {
        val out = ArrayList<T>(end - offset)
        var local: List<T>? = null
        for (index in offset until end) {
            val page = index / PAGE_SIZE
            val held = itemsOf(page)
            if (held != null) {
                held.getOrNull(index - page * PAGE_SIZE)?.let { out += it }
                continue
            }
            val fallback = local ?: readPage(offset, end - offset).also { local = it }
            fallback.getOrNull(index - offset)?.let { out += it }
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun itemsOf(page: Int): List<T>? = state.pages[page] as List<T>?
}
