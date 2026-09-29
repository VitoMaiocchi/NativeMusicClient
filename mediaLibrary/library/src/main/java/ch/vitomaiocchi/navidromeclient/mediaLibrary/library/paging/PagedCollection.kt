package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.paging

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.lazy.LambdaLazyList
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val PAGE_SIZE = 50

/**
 * A server-sorted collection mirrored into the cache.
 *
 * Reads are cache-first per page: [window] only calls the server for the
 * page-aligned slices it does not already hold, so a read stays offline-safe and
 * a page that is already cached never costs a request.
 */
internal interface PagedCollection<T : Any> {
    val key: String

    /** Advances after [refresh] rewrote the cached order, so a live source re-reads. */
    val version: StateFlow<Long>

    /** The list's length: the server's count once known, the cached count until then. */
    suspend fun total(): Int

    /** Cache-first slice [offset, offset + size), fetching the pages it is missing. */
    suspend fun window(offset: Int, size: Int): List<T>

    /** Re-reads offset 0 and replaces the cached head. Errors propagate. */
    suspend fun refresh()
}

/**
 * Per-scope state that outlives a single collection instance. A collected list
 * and a later `refreshAlbums` call build *different* instances, so the paging
 * bookkeeping (the server total, the pages held, the version signal) has to live
 * outside both. One lock per scope keeps a background refresh from interleaving
 * its writes with a page fetch of the same scope.
 */
internal class ScopeState {
    val version = MutableStateFlow(0L)
    val lock = Mutex()

    @Volatile
    var total: Int? = null

    /**
     * The pages the server handed over, keyed by page number and held in the
     * order it sent them. A page that is absent was never fetched - or was
     * dropped by a refresh - and is the only case a read has to consult the
     * cache on its own. Untyped because one scope only ever holds one row type.
     */
    val pages = HashMap<Int, List<*>>()

    /** Pages a read already tried and could not fetch, so scrolling does not retry. */
    val failedPages = HashSet<Int>()
}

internal object ScopeSignals {
    private val states = ConcurrentHashMap<String, ScopeState>()

    fun of(key: String): ScopeState = states.getOrPut(key) { ScopeState() }

    fun bump(key: String) {
        of(key).version.update { it + 1 }
    }
}

/**
 * A [PagedCollection] that fetches through [fetchPage] and stores through
 * [storePage], neither of which knows about the other. [read] answers from the
 * cache: the collection never keeps rows of its own.
 */
internal class ScopedCollection<T : Any>(
    override val key: String,
    private val fetchPage: suspend (offset: Int, size: Int) -> Page<T>,
    private val storePage: suspend (Page<T>) -> Unit,
    private val read: suspend () -> List<T>,
) : PagedCollection<T> {

    private val state = ScopeSignals.of(key)

    override val version: StateFlow<Long> get() = state.version

    override suspend fun total(): Int = state.lock.withLock { state.total ?: read().size }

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
                ?: if (page.items.size < PAGE_SIZE) page.items.size else null
            if (total != null) state.total = total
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
     * the cached rows by their own order, so an offline scroll still shows what
     * had already been fetched rather than nothing.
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
            val fallback = local ?: read().also { local = it }
            fallback.getOrNull(index)?.let { out += it }
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun itemsOf(page: Int): List<T>? = state.pages[page] as List<T>?
}

/**
 * The collection as a [LazyList]: the length the server reported, and a row that
 * reads its page the first time something looks at it. A refresh rewrites the
 * cached head and the flow re-emits, so the length and the rows follow it.
 */
internal fun <T : Any, R : Any> PagedCollection<T>.asLazyList(map: (T) -> R): Flow<LazyList<R>> = flow {
    // Read the version before the list, so a refresh that lands while the first
    // list is being built is seen here rather than lost between the two.
    val seen = version.value
    emit(lazyListOf(map))
    version.collect { current ->
        if (current != seen) emit(lazyListOf(map))
    }
}

private suspend fun <T : Any, R : Any> PagedCollection<T>.lazyListOf(map: (T) -> R): LazyList<R> =
    LambdaLazyList(total()) { index ->
        object : Entry<R> {
            // The row, once its page has been read. Held here so [peek] can hand
            // it back without another read, and so a row is mapped exactly once.
            @Volatile
            private var cached: R? = null

            override fun peek(): R? = cached

            override fun observe(): Flow<R?> = flow {
                // Nothing read yet: emit the placeholder until the page lands.
                emit(cached)
                if (cached == null) {
                    cached = runCatching { window(index, 1) }.getOrNull()?.firstOrNull()?.let(map)
                    emit(cached)
                }
            }.distinctUntilChanged()
        }
    }
