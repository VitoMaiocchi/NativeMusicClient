package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Track

/** An album together with its tracklist, as one server call returns it. */
data class AlbumDetail(val album: Album, val tracks: List<Track>)

/** An artist together with its albums, as one server call returns it. */
data class ArtistDetail(val artist: Artist, val albums: List<Album>)

/** A playlist together with its entries, as one server call returns it. */
data class PlaylistDetail(val playlist: Playlist, val tracks: List<Track>)

/** One combined search response, split by entity. */
data class SearchPage(
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
)

/**
 * Everything the library needs from a server, and nothing about how it is asked.
 * The single implementation fronts both wire protocols, so no caller can tell
 * Subsonic from Navidrome's native REST API - or that there are two at all.
 */
interface RemoteLibrary {
    suspend fun songsPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<Track>
    suspend fun albumsPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<Album>
    suspend fun artistsPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<Artist>

    suspend fun song(id: String): Track?
    suspend fun album(id: String): AlbumDetail
    suspend fun artist(id: String): ArtistDetail
    suspend fun playlists(): List<Playlist>
    suspend fun playlist(id: String): PlaylistDetail

    suspend fun search(query: String, offset: Int, size: Int): SearchPage

    suspend fun setRating(id: String, rating: Int)
    suspend fun setStarred(id: String, starred: Boolean)
    suspend fun scrobble(id: String, timestampMillis: Long)

    /** URL-only endpoints, fed to the image loader and the player. */
    fun coverArtUrl(coverArtId: String, size: Int): String
    fun streamUrl(trackId: String): String
}
