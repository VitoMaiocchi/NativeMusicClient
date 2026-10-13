package ch.vitomaiocchi.navidromeclient.interfaces

import kotlinx.coroutines.flow.Flow
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration

interface MediaLibrary {
    //true of offline; false if online; will update according to network status
    fun offline(): Flow<Boolean>

    //actual media library
    fun getTracks(trackList: TrackList): Flow<LazyList<Track>>
    fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Album>>
    fun getArtists(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Artist>>
    fun search(query: String): Flow<LazyList<SearchResult>>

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

    //Media Sources
    fun coverArt(track: Track, size: Int): Flow<CoverArt>
    fun coverArt(album: Album, size: Int): Flow<CoverArt>
    fun coverArt(artist: Artist, size: Int): Flow<CoverArt>
    fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt>

    fun audioSource(track: Track): AudioSource
}
