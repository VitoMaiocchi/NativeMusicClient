package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.LibSearchResult
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack


interface LocalLibrary {
    //fetch data from the local persistent database
    //the database should implement some efficient mechanism for resolving these queries
    fun getTracks(trackList: TrackList): List<LibTrack>
    fun getAlbums(sortType: SortType, sortOrder: SortOrder): List<LibAlbum>
    fun getArtists(sortType: SortType, sortOrder: SortOrder): List<LibArtist>
    fun search(query: String): List<LibSearchResult>

    fun getPlaylists(): List<LibPlaylist>
    fun artistAlbums(artistId: String): List<LibAlbum>

    fun track(id: String): LibTrack?
    fun album(id: String): LibAlbum?
    fun artist(id: String): LibArtist?
    fun playlist(id: String): LibPlaylist?

    //update database with new data
    //if an item with the same id is already present it will update its information
    //else it will create a new entry in the database

    fun updateTracks(tracks: List<LibTrack>)
    fun updateAlbums(albums: List<LibAlbum>)
    fun updateArtists(artists: List<LibArtist>)
    fun updatePlaylists(playlists: List<LibPlaylist>)

    fun updateTrack(track: LibTrack) = updateTracks(listOf(track))
    fun updateAlbum(album: LibAlbum) = updateAlbums(listOf(album))
    fun updateArtist(artist: LibArtist) = updateArtists(listOf(artist))
    fun updatePlaylist(playlist: LibPlaylist) = updatePlaylists(listOf(playlist))

    fun updatePlaylistContent(playlist: LibPlaylist, tracks: List<LibTrack>)

    //these will be added later (not relevant for the moment)
//    suspend fun setRating(trackId: String, rating: Int)
//    suspend fun setStarred(id: String, starred: Boolean)
//
//    /** [timestamp] is time since the Unix epoch. */
//    suspend fun scrobble(trackId: String, timestamp: Duration)
}
