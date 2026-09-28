package ch.vitomaiocchi.navidromeclient.mediaLibrary.paging
import androidx.paging.PagingSource
import androidx.paging.PagingState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI

/**
 * Search is deliberately not cached (README 7.3): a query is a transient view of
 * the server, so this source talks to the backend directly.
 */
internal class SearchPagingSource(
    private val backend: BackendAPI,
    private val query: String,
) : PagingSource<Int, SearchResult>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, SearchResult> {
        val page = params.key ?: 0
        val size = params.loadSize
        return try {
            val result = backend.search(query, page * size, size)
            val items = buildList {
                addAll(result.tracks.map { SearchResult.TrackResult(it) })
                addAll(result.albums.map { SearchResult.AlbumResult(it) })
                addAll(result.artists.map { SearchResult.ArtistResult(it) })
            }
            val exhausted = result.tracks.size < size &&
                    result.albums.size < size &&
                    result.artists.size < size
            LoadResult.Page(
                data = items,
                prevKey = if (page == 0) null else page - 1,
                nextKey = if (exhausted) null else page + 1,
            )
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, SearchResult>): Int? = null
}
