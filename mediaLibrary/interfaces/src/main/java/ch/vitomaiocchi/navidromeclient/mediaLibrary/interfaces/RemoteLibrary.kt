package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Starred
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration

/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

/**
 * Implementation Requirements:
 *
 * All server communication happens here.
 * connection combines the Android network status with the server reachability.
 * Calls throw if the server can't be reached.
 */
interface RemoteLibrary {
    val connection: StateFlow<Connection>

    //the query of the list filters the collection; empty means the whole list
    suspend fun tracksPage(list: TrackList.Library, offset: Int, size: Int): Page<LibTrack>
    suspend fun albumsPage(list: AlbumList.Library, offset: Int, size: Int): Page<LibAlbum>
    suspend fun artistsPage(list: ArtistList.Library, offset: Int, size: Int): Page<LibArtist>
    suspend fun playlists(): List<LibPlaylist>

    //null if it does not exist on the server
    suspend fun track(id: String): LibTrack?
    suspend fun album(id: String): AlbumDetail?
    suspend fun artist(id: String): ArtistDetail?
    suspend fun playlist(id: String): PlaylistDetail?

    //everything that is starred
    suspend fun starred(): Starred

    suspend fun setRating(id: String, rating: Int)
    suspend fun setStarred(id: String, starred: Boolean)
    //timestamp is time since the Unix epoch.
    suspend fun scrobble(id: String, timestamp: Duration)

    //urls including credentials, for the image loader and the player
    fun coverArtUrl(coverArtId: String, size: Int): String
    fun streamUrl(trackId: String): String
}
