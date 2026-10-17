package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album as ApiAlbum
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist as ApiArtist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist as ApiPlaylist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track as ApiTrack
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.PagedMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.EagerLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.emptyLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging.asLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.tracklist.TrackListLoader
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * The lazy-list half of [MediaLibrary][ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary]:
 * every read that hands back a [LazyList], plus the refresh that re-reads it.
 *
 * Each [AbstractList][ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList]
 * names one request, and is answered the same way whatever it is: the list it
 * names, read page by page out of the memory cache, which asks the disk and the
 * wire together and revalidates what the disk answered. A library list carries a
 * query, and that query is simply part of what names the request - a search is
 * the same sorted list with one more word in it, not a different kind of read.
 * The only read that is not paged is a playlist list, which the server hands back
 * whole.
 */
internal class Complex(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val cache: MemoryCache,
) {

    private val loader = TrackListLoader(remote, local, cache)

    // --- Track lists ---

    fun tracks(trackList: TrackList): Flow<LazyList<ApiTrack>> {
        val memory = loader.memory(trackList) ?: return flowOf(emptyLazyList())
        return memory.asLazyList { track -> track.toApi() }
            .onStart { cache.scope.launch { runCatching { memory.refresh() } } }
    }

    suspend fun refreshTracks(trackList: TrackList) {
        loader.memory(trackList)?.refresh()
    }

    // --- Album lists---

    fun albums(albumList: AlbumList): Flow<LazyList<ApiAlbum>> {
        val memory = albumsMemory(albumList)
        return memory.asLazyList { album -> album.toApi() }
            .onStart { cache.scope.launch { runCatching { memory.refresh() } } }
    }

    suspend fun refreshAlbums(albumList: AlbumList) {
        albumsMemory(albumList).refresh()
    }

    // --- Artist lists ---

    fun artists(artistList: ArtistList): Flow<LazyList<ApiArtist>> {
        val memory = artistsMemory(artistList)
        return memory.asLazyList { artist -> artist.toApi() }
            .onStart { cache.scope.launch { runCatching { memory.refresh() } } }
    }

    suspend fun refreshArtists(artistList: ArtistList) {
        artistsMemory(artistList).refresh()
    }

    // --- Playlist lists ---

    fun playlists(): Flow<LazyList<ApiPlaylist>> =
        playlistsMemory().flow().map { rows -> EagerLazyList(rows.map { it.toApi() }) }

    suspend fun refreshPlaylists() {
        playlistsMemory().refresh()
    }

    private fun albumsMemory(albumList: AlbumList): PagedMemory<LibAlbum> = when (albumList) {
        is AlbumList.Artist -> {
            // The artist's albums arrive with the artist, in one call, but they are
            // still cached page by page, which is what makes them readable offline.
            // The row rides the wire hook rather than the store, so it reaches disk
            // even when the albums are the ones an earlier read already cached.
            var artist: LibArtist? = null
            cache.paged(
                key = "artistAlbums:${albumList.artistId}",
                localPage = { offset, size -> local.getAlbums(albumList, offset, size) },
                localSize = { local.getAlbumsSize(albumList) },
                remotePage = { offset, _ ->
                    if (offset > 0) null
                    else remote.artist(albumList.artistId).let {
                        artist = it.artist
                        RemotePage(it.albums, it.albums.size)
                    }
                },
                storeLocal = { local.updateAlbums(it) },
                detail = true,
                onRemote = { artist?.let { local.updateArtist(it) } },
            )
        }

        is AlbumList.Library -> cache.paged(
            key = "albums:${albumList.sortType}:${albumList.sortOrder}:${albumList.query}",
            localPage = { offset, size -> local.getAlbums(albumList, offset, size) },
            localSize = { local.getAlbumsSize(albumList) },
            remotePage = { offset, size ->
                remote.albumsPage(albumList.sortType, albumList.sortOrder, albumList.query, offset, size)
                    .let { RemotePage(it.items, it.total) }
            },
            storeLocal = { local.updateAlbums(it) },
        )
    }

    private fun artistsMemory(artistList: ArtistList): PagedMemory<LibArtist> = when (artistList) {
        is ArtistList.Library -> cache.paged(
            key = "artists:${artistList.sortType}:${artistList.sortOrder}:${artistList.query}",
            localPage = { offset, size -> local.getArtists(artistList, offset, size) },
            localSize = { local.getArtistsSize(artistList) },
            remotePage = { offset, size ->
                remote.artistsPage(artistList.sortType, artistList.sortOrder, artistList.query, offset, size)
                    .let { RemotePage(it.items, it.total) }
            },
            storeLocal = { local.updateArtists(it) },
        )
    }

    private fun playlistsMemory() =
        cache.simple<LibPlaylist>(
            key = "playlists",
            local = { local.getPlaylists() },
            remote = { remote.playlists() },
            store = { local.updatePlaylists(it) },
        )
}
