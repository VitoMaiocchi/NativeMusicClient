package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.simple

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album as ApiAlbum
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist as ApiArtist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist as ApiPlaylist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track as ApiTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.SimpleMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The half of [MediaLibrary][ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary]
 * that hands back rows rather than lazy lists: whole lists of playlists, an
 * artist's albums, and the single-row reads. Each is one memory page, filled from
 * disk and from the wire together.
 */
internal class Simple(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val cache: MemoryCache,
) {

    fun getPlaylists(): Flow<List<ApiPlaylist>> =
        playlistsMemory().flow().map { rows -> rows.map { it.toApi() } }

    suspend fun refreshPlaylists() {
        playlistsMemory().refresh()
    }

    fun artistAlbums(artistId: String): Flow<List<ApiAlbum>> =
        artistAlbumsMemory(artistId).flow().map { rows -> rows.map { it.toApi() } }

    suspend fun refreshArtistAlbums(artistId: String) {
        artistAlbumsMemory(artistId).refresh()
    }

    fun track(id: String): Flow<ApiTrack?> =
        cache.simple(
            key = "track:$id",
            local = { listOfNotNull(local.track(id)) },
            remote = { listOfNotNull(remote.track(id)) },
            store = { local.updateTracks(it) },
        ).flow().map { rows -> rows.firstOrNull()?.toApi() }

    fun album(id: String): Flow<ApiAlbum?> {
        // The detail call yields the album and its tracklist together. Only the
        // album row is cached; the tracklist is written straight to disk, which is
        // what makes an offline album read possible. That write must happen even
        // when the row is one an albums list already cached, so it rides [onRemote].
        var children: List<LibTrack> = emptyList()
        return cache.simple(
            key = "album-row:$id",
            local = { listOfNotNull(local.album(id)) },
            remote = { listOfNotNull(remote.album(id).also { children = it.tracks }.album) },
            onRemote = { local.updateTracks(children) },
            store = { rows -> rows.forEach { local.updateAlbum(it) } },
        ).flow().map { rows -> rows.firstOrNull()?.toApi() }
    }

    fun artist(id: String): Flow<ApiArtist?> {
        // As above: the artist row is cached, the albums the call carries are not.
        var children: List<LibAlbum> = emptyList()
        return cache.simple(
            key = "artist-row:$id",
            local = { listOfNotNull(local.artist(id)) },
            remote = { listOfNotNull(remote.artist(id).also { children = it.albums }.artist) },
            onRemote = { local.updateAlbums(children) },
            store = { rows -> rows.forEach { local.updateArtist(it) } },
        ).flow().map { rows -> rows.firstOrNull()?.toApi() }
    }

    fun playlist(id: String): Flow<ApiPlaylist?> {
        // The playlist and its entries arrive together; the entries are rewritten
        // on every answered call so a cached row cannot hide a stale tracklist.
        var row: LibPlaylist? = null
        var children: List<LibTrack> = emptyList()
        return cache.simple(
            key = "playlist-row:$id",
            local = { listOfNotNull(local.playlist(id)) },
            remote = {
                listOfNotNull(remote.playlist(id).also { row = it.playlist; children = it.tracks }.playlist)
            },
            onRemote = { row?.let { local.updatePlaylistContent(it, children) } },
            store = {},
        ).flow().map { rows -> rows.firstOrNull()?.toApi() }
    }

    private fun playlistsMemory(): SimpleMemory<LibPlaylist> =
        cache.simple(
            key = "playlists",
            local = { local.getPlaylists() },
            remote = { remote.playlists() },
            store = { local.updatePlaylists(it) },
        )

    private fun artistAlbumsMemory(artistId: String): SimpleMemory<LibAlbum> {
        // The call carries the artist row beside its albums. The albums are written
        // when they changed; the row rides [onRemote] so it still reaches disk when
        // the albums are the ones already held and the store would be skipped.
        var artist: LibArtist? = null
        return cache.simple(
            key = "artistAlbums:$artistId",
            local = { local.artistAlbums(artistId) },
            remote = { remote.artist(artistId).also { artist = it.artist }.albums },
            onRemote = { artist?.let { local.updateArtist(it) } },
            store = { rows -> local.updateAlbums(rows) },
        )
    }
}
