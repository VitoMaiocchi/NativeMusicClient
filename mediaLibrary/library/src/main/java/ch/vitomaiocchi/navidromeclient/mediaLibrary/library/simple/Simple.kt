package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.simple

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album as ApiAlbum
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist as ApiArtist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist as ApiPlaylist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track as ApiTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.onCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/**
 * The half of [MediaLibrary][ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary]
 * that hands back rows rather than lazy lists: whole lists of playlists, an
 * artist's albums, and the single-row reads. All of them follow the same
 * cache-first pattern - answer, revalidate, answer again.
 */
internal class Simple(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) {

    fun getPlaylists(): Flow<List<ApiPlaylist>> = cacheFirst(
        read = { onCache { local.getPlaylists() }.map { it.toApi() } },
        refresh = { refreshPlaylists() },
    )

    fun artistAlbums(artistId: String): Flow<List<ApiAlbum>> = cacheFirst(
        read = { onCache { local.artistAlbums(artistId) }.map { it.toApi() } },
        refresh = { refreshArtistAlbums(artistId) },
    )

    fun track(id: String): Flow<ApiTrack?> = cacheFirst(
        read = { onCache { local.track(id) }?.toApi() },
        refresh = { ensureTrack(id) },
    )

    fun album(id: String): Flow<ApiAlbum?> = cacheFirst(
        read = { onCache { local.album(id) }?.toApi() },
        refresh = { ensureAlbum(id) },
    )

    fun artist(id: String): Flow<ApiArtist?> = cacheFirst(
        read = { onCache { local.artist(id) }?.toApi() },
        refresh = { ensureArtist(id) },
    )

    fun playlist(id: String): Flow<ApiPlaylist?> = cacheFirst(
        read = { onCache { local.playlist(id) }?.toApi() },
        refresh = { ensurePlaylist(id) },
    )

    suspend fun refreshPlaylists() {
        val playlists = remote.playlists()
        onCache { local.updatePlaylists(playlists) }
    }

    suspend fun refreshArtistAlbums(artistId: String) {
        val detail = remote.artist(artistId)
        onCache {
            local.updateArtist(detail.artist)
            local.updateAlbums(detail.albums)
        }
    }

    private suspend fun ensureTrack(id: String) {
        if (onCache { local.track(id) } != null) return
        remote.track(id)?.let { track -> onCache { local.updateTrack(track) } }
    }

    private suspend fun ensureAlbum(id: String) {
        if (onCache { local.album(id) } != null) return
        val detail = remote.album(id)
        onCache {
            local.updateAlbum(detail.album)
            local.updateTracks(detail.tracks)
        }
    }

    private suspend fun ensureArtist(id: String) {
        if (onCache { local.artist(id) } != null) return
        val detail = remote.artist(id)
        onCache {
            local.updateArtist(detail.artist)
            local.updateAlbums(detail.albums)
        }
    }

    private suspend fun ensurePlaylist(id: String) {
        if (onCache { local.playlist(id) } != null) return
        val detail = remote.playlist(id)
        onCache { local.updatePlaylistContent(detail.playlist, detail.tracks) }
    }

    /**
     * The cache-first pattern for a whole list or a single row: answer from the
     * cache, revalidate, then answer again. Revalidation failure is silent - the
     * cache already answered, which is the point of it.
     */
    private fun <T> cacheFirst(read: suspend () -> T, refresh: suspend () -> Unit): Flow<T> = flow {
        emit(read())
        runCatching { refresh() }
        emit(read())
    }.distinctUntilChanged()
}
