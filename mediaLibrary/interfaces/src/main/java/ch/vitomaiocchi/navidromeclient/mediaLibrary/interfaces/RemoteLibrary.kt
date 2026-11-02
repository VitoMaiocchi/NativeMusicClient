package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail


/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */
interface RemoteLibrary {
    //the query filters the collection the page is taken out of; empty means the whole list
    suspend fun tracksPage(sortType: SortType, sortOrder: SortOrder, query: String, offset: Int, size: Int): Page<LibTrack>
    suspend fun albumsPage(sortType: SortType, sortOrder: SortOrder, query: String, offset: Int, size: Int): Page<LibAlbum>
    suspend fun artistsPage(sortType: SortType, sortOrder: SortOrder, query: String, offset: Int, size: Int): Page<LibArtist>
    suspend fun playlists(): List<LibPlaylist>

    suspend fun track(id: String): LibTrack?
    suspend fun album(id: String): AlbumDetail
    suspend fun artist(id: String): ArtistDetail
    suspend fun playlist(id: String): PlaylistDetail

    /** Reachability probe: returns normally if the server answers, throws otherwise. */
    suspend fun ping()

    suspend fun setRating(id: String, rating: Int)
    suspend fun setStarred(id: String, starred: Boolean)
    suspend fun scrobble(id: String, timestampMillis: Long)

    /** URL-only endpoints, fed to the image loader and the player. */
    fun coverArtUrl(coverArtId: String, size: Int): String
    fun streamUrl(trackId: String): String
}
