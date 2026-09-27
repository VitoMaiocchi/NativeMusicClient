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
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import kotlin.time.Duration

/*
The MediaLibrary is responsible for providing metadata about the Music Library.
It is responsible for fetching and storing this data from the server.
it does not cache Images or audio only metadata.
It provides a full persistent offline cache of this data.

The types in :types are complete: no nulls, no placeholders. The server returns
them that way in practice, and where it does not, an item that cannot be described
completely is dropped or filled in here, so the ui never receives a half-known
Track or Album and never has to render around a missing field.
 */

interface MediaLibrary {
    /*
    Lists that can be long and are paged as they are read come back as PagingData;
    lists that are always short enough to hold at once come back as a plain List.
     */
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

    /**
     * Reports that [trackId] was played, at [timestamp] - a wall clock time, as a
     * Duration since the Unix epoch, which is what the server takes.
     */
    suspend fun scrobble(trackId: String, timestamp: Duration)

    /**
     * Re-fetches a page, so whatever reads it next gets the current data from the
     * server instead of the cached copy. One overload per page above, taking the
     * same arguments as the getter that reads it.
     *
     * Suspends until the re-fetch is done, so a caller can hold a pull-to-refresh
     * indicator for exactly as long as it takes.
     *
     * No overload for search: search results are not cached, so there is nothing to
     * refresh - the next query reads the server anyway.
     */
    suspend fun refresh(trackList: TrackList)
    suspend fun refreshAlbums(sortType: SortType, sortOrder: SortOrder)
    suspend fun refreshArtists(sortType: SortType, sortOrder: SortOrder)
    suspend fun refreshPlaylists()
    suspend fun refreshArtistAlbums(artistId: String)

    //raw urls
    // Requirement on the implementation: these urls must not leak credentials.
    // The urls still have to be loadable by Coil and ExoPlayer, so dropping the
    // credential is not an option - it has to be present but not the raw
    // password. Subsonic supports a salted token (t= plus s=) in place of the
    // plaintext p= that Subsonic.url() currently sends; that swap belongs in the
    // :mediaLibrary implementation, not here. Until it is made, every url these
    // return puts the user's password into logs, image and audio cache indexes,
    // and any crash report that records urls.
    fun getImageUrl(coverArtId: String, size: Int): String
    fun getAudioStreamUrl(trackId: String): String
}
