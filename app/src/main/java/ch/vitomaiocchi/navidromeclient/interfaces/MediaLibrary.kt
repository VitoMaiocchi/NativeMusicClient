package ch.vitomaiocchi.navidromeclient.interfaces
import kotlinx.coroutines.flow.Flow
import androidx.paging.PagingData
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList

/*
The MediaLibrary is responsible for providing metadata about the Music Library.
It is responsible for fetching and storing this data from the server.
it does not cache Images or audio only metadata.
It provides a full persistent offline cache of this data.
 */

interface MediaLibrary {
    fun getTrack(trackList: TrackList): Flow<PagingData<Track>>

    fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Album>>
    fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<PagingData<Artist>>

    fun getPlaylists(): Flow<PagingData<Playlist>>
    fun search(query: String): Flow<PagingData<SearchResult>>

    fun artistAlbums(artistId: String): Flow<PagingData<Album>>

    fun track(id: String): Flow<Track?>
    fun album(id: String): Flow<Album?>
    fun artist(id: String): Flow<Artist?>
    fun playlist(id: String): Flow<Playlist?>

    fun imageSource(coverArtId: String, size: Int): ImageSource?

    suspend fun setRating(trackId: String, rating: Int)
    suspend fun setStarred(id: String, starred: Boolean)
    suspend fun scrobble(trackId: String, timestamp: Long)

    suspend fun refresh(id: String)

    //raw urls
    fun getImageUrl(coverArtId: String, size: Int): String
    fun getAudioStreamUrl(trackId: String): String
}
