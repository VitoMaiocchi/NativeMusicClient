package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Change
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ListInfo
import kotlinx.coroutines.flow.Flow

/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

/**
 * Implementation Requirements:
 *
 * Persistent cache of what was fetched from the server. It never sorts or counts lists itself.
 * Lists are stored in the order the server returned them.
 * Every write must be announced in changes.
 */
interface LibraryCache {
    //items by id. null if not cached
    suspend fun track(id: String): LibTrack?
    suspend fun album(id: String): LibAlbum?
    suspend fun artist(id: String): LibArtist?
    suspend fun playlist(id: String): LibPlaylist?
    suspend fun tracks(ids: List<String>): List<LibTrack?>

    //if an item with the same id is already present it will update it
    suspend fun putTracks(tracks: List<LibTrack>)
    suspend fun putAlbums(albums: List<LibAlbum>)
    suspend fun putArtists(artists: List<LibArtist>)
    suspend fun putPlaylists(playlists: List<LibPlaylist>)

    //lists in server order. this includes album and playlist content and artist albums
    //returns the ids at offset until offset + size. null where not cached
    suspend fun listPage(list: AbstractList<*>, offset: Int, size: Int): List<String?>
    suspend fun listInfo(list: AbstractList<*>): ListInfo?
    //replaces the ids at offset. a different total clears the rest of the list
    suspend fun putListPage(list: AbstractList<*>, offset: Int, ids: List<String>, total: Int)
    suspend fun clearList(list: AbstractList<*>)

    //annotations
    //everything not in these sets is not starred
    suspend fun replaceStarred(tracks: Set<String>, albums: Set<String>, artists: Set<String>)
    suspend fun setRating(id: String, rating: Int)
    suspend fun setStarred(id: String, starred: Boolean)

    val changes: Flow<Change>
}
