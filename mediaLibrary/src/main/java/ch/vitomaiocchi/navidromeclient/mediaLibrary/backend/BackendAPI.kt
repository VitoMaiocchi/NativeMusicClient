package ch.vitomaiocchi.navidromeclient.mediaLibrary.backend
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track

/** A slice of a server-side sorted collection plus the (optional) total size. */
internal data class Page<T>(
    val items: List<T>,
    val total: Int?,
)

internal data class AlbumDetail(val album: Album, val tracks: List<Track>)
internal data class ArtistDetail(val artist: Artist, val albums: List<Album>)
internal data class PlaylistDetail(val playlist: Playlist, val tracks: List<Track>)
internal data class SearchPage(
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
)

/**
 * Exactly the operations the repository needs. Implemented by [DefaultBackendAPI]
 * as a composition of the two wire protocols; nothing above this point knows
 * which protocol a call ended up using.
 */
internal interface BackendAPI {
    suspend fun songsPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<Track>
    suspend fun albumsPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<Album>
    suspend fun artistsPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<Artist>

    suspend fun starredTracks(): List<Track>
    suspend fun starredAlbums(): List<Album>

    suspend fun song(id: String): Track?
    suspend fun album(id: String): AlbumDetail
    suspend fun artist(id: String): ArtistDetail
    suspend fun playlists(): List<Playlist>
    suspend fun playlist(id: String): PlaylistDetail

    suspend fun search(query: String, offset: Int, size: Int): SearchPage

    suspend fun setRating(id: String, rating: Int)
    suspend fun setStarred(id: String, starred: Boolean)
    suspend fun scrobble(id: String, timestampMillis: Long)
}
