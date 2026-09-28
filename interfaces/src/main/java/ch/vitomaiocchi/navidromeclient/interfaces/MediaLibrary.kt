package ch.vitomaiocchi.navidromeclient.interfaces

import kotlinx.coroutines.flow.Flow
import androidx.paging.PagingData
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.TrackListItem
import kotlin.time.Duration

interface MediaLibrary {
    fun getTracks(trackList: TrackList): Flow<List<TrackListItem>>

    fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Album>>
    fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Artist>>
    fun search(query: String): Flow<PagingData<SearchResult>>

    fun getPlaylists(): Flow<List<Playlist>>
    fun artistAlbums(artistId: String): Flow<List<Album>>

    fun track(id: String): Flow<Track?>
    fun album(id: String): Flow<Album?>
    fun artist(id: String): Flow<Artist?>
    fun playlist(id: String): Flow<Playlist?>

    suspend fun setRating(trackId: String, rating: Int)
    suspend fun setStarred(id: String, starred: Boolean)

    /** [timestamp] is time since the Unix epoch. */
    suspend fun scrobble(trackId: String, timestamp: Duration)

    /** Re-reads the page it names from the server and updates the cached copy. */
    suspend fun refresh(trackList: TrackList)
    suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder)
    suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder)
    suspend fun refreshPlaylists()
    suspend fun refreshArtistAlbums(artistId: String)

    fun getImageUrl(coverArtId: String, size: Int): String
    fun getAudioStreamUrl(trackId: String): String
}
