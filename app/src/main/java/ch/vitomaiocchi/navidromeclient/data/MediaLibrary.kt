package ch.vitomaiocchi.navidromeclient.data

import kotlinx.coroutines.flow.Flow
import androidx.paging.PagingData
import ch.vitomaiocchi.navidromeclient.domain.model.Album
import ch.vitomaiocchi.navidromeclient.domain.model.Artist
import ch.vitomaiocchi.navidromeclient.domain.model.Playlist
import ch.vitomaiocchi.navidromeclient.domain.model.Track

enum class SortType {
    RECENTLY_ADDED,
    RECENTLY_LISTENED,
    TOP_RATED,
    STARRED_DATE,
    MOST_PLAYED,
}

enum class SortOrder {
    ASCENDING,
    DESCENDING
}
sealed interface SearchResult {
    data class TrackResult(val track: Track) : SearchResult
    data class AlbumResult(val album: Album) : SearchResult
    data class ArtistResult(val artist: Artist) : SearchResult
    data class PlaylistResult(val playlist: Playlist) : SearchResult
}

interface MediaLibrary {
    fun getTracks(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Track>>
    fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Album>>
    fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Artist>>

    fun getPlaylists(): Flow<PagingData<Playlist>>
    fun search(query: String): Flow<PagingData<SearchResult>>

    fun albumTracks(albumId: String): Flow<PagingData<Track>>
    fun artistAlbums(artistId: String): Flow<PagingData<Album>>
    fun playlistTracks(playlistId: String): Flow<PagingData<Track>>

    fun track(id: String): Flow<Track?>
    fun album(id: String): Flow<Album?>
    fun artist(id: String): Flow<Artist?>
    fun playlist(id: String): Flow<Playlist?>

    fun imageSource(coverArtId: String, size: Int): ImageSource?

    suspend fun setRating(trackId: String, rating: Int)
    suspend fun setStarred(id: String, starred: Boolean)
    suspend fun scrobble(trackId: String, timestamp: Long)

    suspend fun refresh(id: String)
}