package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album as ApiAlbum
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist as ApiArtist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track as ApiTrack
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.PagedMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.emptyLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging.asLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.tracklist.TrackListLoader
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * The lazy-list half of [MediaLibrary][ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary]:
 * every read that hands back a [LazyList], plus the refresh that re-reads it.
 * A request hands back its length straight away and fills its pages on demand
 * from the memory cache, which asks the disk and the wire together.
 */
internal class Complex(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val cache: MemoryCache,
) {

    private val scope: CoroutineScope = cache.scope
    private val loader = TrackListLoader(remote, local, cache)
    private val search = Search(remote, local)

    fun getTracks(trackList: TrackList): Flow<LazyList<ApiTrack>> {
        val memory = loader.memory(trackList) ?: return flowOf(emptyLazyList())
        return memory.asLazyList { track -> track.toApi() }
            .onStart { scope.launch { runCatching { memory.refresh() } } }
    }

    fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<ApiAlbum>> {
        val memory = albums(sortType, sortOrder)
        return memory.asLazyList { album -> album.toApi() }
            .onStart { scope.launch { runCatching { memory.refresh() } } }
    }

    fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<ApiArtist>> {
        val memory = artists(sortType, sortOrder)
        return memory.asLazyList { artist -> artist.toApi() }
            .onStart { scope.launch { runCatching { memory.refresh() } } }
    }

    fun search(query: String): Flow<LazyList<SearchResult>> = search.search(query)

    suspend fun refresh(trackList: TrackList) {
        loader.memory(trackList)?.refresh()
    }

    suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) {
        albums(sortType, sortOrder).refresh()
    }

    suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) {
        artists(sortType, sortOrder).refresh()
    }

    private fun albums(sortType: SortType, sortOrder: SortOrder): PagedMemory<LibAlbum> =
        cache.paged(
            key = "albums:$sortType:$sortOrder",
            localPage = { offset, size -> local.getAlbums(sortType, sortOrder, offset, size) },
            localSize = { local.getAlbumsSize() },
            remotePage = { offset, size ->
                remote.albumsPage(sortType, sortOrder, offset, size)
                    .let { RemotePage(it.items, it.total) }
            },
            storeLocal = { local.updateAlbums(it) },
        )

    private fun artists(sortType: SortType, sortOrder: SortOrder): PagedMemory<LibArtist> =
        cache.paged(
            key = "artists:$sortType:$sortOrder",
            localPage = { offset, size -> local.getArtists(sortType, sortOrder, offset, size) },
            localSize = { local.getArtistsSize() },
            remotePage = { offset, size ->
                remote.artistsPage(sortType, sortOrder, offset, size)
                    .let { RemotePage(it.items, it.total) }
            },
            storeLocal = { local.updateArtists(it) },
        )
}
