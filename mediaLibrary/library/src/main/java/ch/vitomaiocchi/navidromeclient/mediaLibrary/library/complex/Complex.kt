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
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.emptyLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging.ScopedCollection
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging.asLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.tracklist.TrackListLoader
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * The lazy-list half of [MediaLibrary][ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary]:
 * every read that hands back a [LazyList], plus the refresh that re-reads it.
 * Serving a list from the cache while a background refresh lands in it is the
 * whole job here.
 */
internal class Complex(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) {

    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loader = TrackListLoader(remote, local)
    private val search = Search(remote, local)

    fun getTracks(trackList: TrackList): Flow<LazyList<ApiTrack>> {
        val collection = loader.collection(trackList) ?: return flowOf(emptyLazyList())
        return collection.asLazyList { track -> track.toApi() }
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<ApiAlbum>> {
        val collection = albums(sortType, sortOrder)
        return collection.asLazyList { album -> album.toApi() }
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<ApiArtist>> {
        val collection = artists(sortType, sortOrder)
        return collection.asLazyList { artist -> artist.toApi() }
            .onStart { workScope.launch { runCatching { collection.refresh() } } }
    }

    fun search(query: String): Flow<LazyList<SearchResult>> = search.search(query)

    suspend fun refresh(trackList: TrackList) {
        loader.collection(trackList)?.refresh()
    }

    suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder) {
        albums(sortType, sortOrder).refresh()
    }

    suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder) {
        artists(sortType, sortOrder).refresh()
    }

    private fun albums(sortType: SortType, sortOrder: SortOrder) = ScopedCollection(
        key = "albums:$sortType:$sortOrder",
        fetchPage = { offset, size -> remote.albumsPage(sortType, sortOrder, offset, size) },
        storePage = { page -> local.updateAlbums(page.items) },
        readPage = { offset, size -> local.getAlbums(sortType, sortOrder, offset, size) },
        readSize = { local.getAlbumsSize() },
    )

    private fun artists(sortType: SortType, sortOrder: SortOrder) = ScopedCollection(
        key = "artists:$sortType:$sortOrder",
        fetchPage = { offset, size -> remote.artistsPage(sortType, sortOrder, offset, size) },
        storePage = { page -> local.updateArtists(page.items) },
        readPage = { offset, size -> local.getArtists(sortType, sortOrder, offset, size) },
        readSize = { local.getArtistsSize() },
    )
}
