package ch.vitomaiocchi.navidromeclient.mediaLibrary.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Paging over a [PagedCollection] that already knows how long the server-side
 * list is.
 *
 * The page positions are absolute offsets into the server's ordering. Because
 * [PagedCollection.total] is known, every load reports how many items sit before
 * and after it, so Paging can hand the grid a list of the full length: the parts
 * that are still on the way show as placeholders instead of the list ending at
 * the last fetched page. Scrolling reaches them, and [load] fetches the page
 * that covers the position.
 *
 * The collection's cache is written both by this source and by a background
 * `refresh`; [PagedCollection.changes] tells the live source when the order it
 * has already presented was rewritten, so it reloads instead of showing stale
 * rows.
 */
internal class ScopedPagingSource<T : Any>(
    private val collection: PagedCollection<T>,
) : PagingSource<Int, T>() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        registerInvalidatedCallback { scope.cancel() }
        scope.launch {
            collection.changes.collect { invalidate() }
        }
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val offset = (params.key ?: 0).coerceAtLeast(0)
        return try {
            val data = collection.window(offset, params.loadSize)
            val total = collection.total()
            val end = offset + data.size
            val hasMore = data.isNotEmpty() && (total <= 0 || end < total)
            LoadResult.Page(
                data = data,
                prevKey = if (offset == 0 || data.isEmpty()) null else maxOf(0, offset - params.loadSize),
                nextKey = if (hasMore) end else null,
                itemsBefore = offset,
                itemsAfter = if (total > 0) maxOf(0, total - end) else 0,
            )
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    /**
     * Re-reads around the item the user is looking at, so an invalidation reloads
     * the window they are in rather than jumping the grid back to the top.
     */
    override fun getRefreshKey(state: PagingState<Int, T>): Int? =
        state.anchorPosition?.let { maxOf(0, it - state.config.initialLoadSize / 2) }
}
