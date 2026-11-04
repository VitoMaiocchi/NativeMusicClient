/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The LazyList half of the MediaLibrary implementation. It exposes track, album, artist and playlist lists and their refresh operations.
*/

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
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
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

internal class Complex(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val cache: MemoryCache,
    private val isOffline: (LibTrack) -> Boolean = { false },
) {

    private val loader = TrackListLoader(remote, local, cache)

    fun tracks(trackList: TrackList): Flow<LazyList<ApiTrack>> {
        val memory = loader.memory(trackList) ?: return flowOf(emptyLazyList())
        return memory.asLazyList { track -> track.toApi(isOffline(track)) }
            .onStart { cache.scope.launch { runCatching { memory.refresh() } } }
    }

    suspend fun refreshTracks(trackList: TrackList) {
        loader.memory(trackList)?.refresh()
    }

    fun albums(albumList: AlbumList): Flow<LazyList<ApiAlbum>> {
        val memory = albumsMemory(albumList)
        return memory.asLazyList { album -> album.toApi() }
            .onStart { cache.scope.launch { runCatching { memory.refresh() } } }
    }

    suspend fun refreshAlbums(albumList: AlbumList) {
        albumsMemory(albumList).refresh()
    }

    fun artists(artistList: ArtistList): Flow<LazyList<ApiArtist>> {
        val memory = artistsMemory(artistList)
        return memory.asLazyList { artist -> artist.toApi() }
            .onStart { cache.scope.launch { runCatching { memory.refresh() } } }
    }

    suspend fun refreshArtists(artistList: ArtistList) {
        artistsMemory(artistList).refresh()
    }

    private var playlistRows: List<LibPlaylist>? = null
    private var playlistList: LazyList<ApiPlaylist>? = null

    fun playlists(): Flow<LazyList<ApiPlaylist>> =
        playlistsMemory().flow().map { rows ->
            val cached = synchronized(this) {
                val held = playlistList
                if (held != null && playlistRows == rows) return@synchronized held
                val fresh = EagerLazyList(rows.map { it.toApi() })
                playlistRows = rows
                playlistList = fresh
                fresh
            }
            cached
        }

    suspend fun refreshPlaylists() {
        playlistsMemory().refresh()
    }

    private fun albumsMemory(albumList: AlbumList): PagedMemory<LibAlbum> = when (albumList) {
        is AlbumList.Artist -> {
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
