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
    suspend fun getTracks(trackList: TrackList): List<LibTrack>
    suspend fun getAlbums(sortType: SortType, sortOrder: SortOrder): List<LibAlbum>
    suspend fun getArtists(sortType: SortType, sortOrder: SortOrder): List<LibArtist>
    suspend fun search(query: String): List<LibSearchResult>

    suspend fun getPlaylists(): List<LibPlaylist>
    suspend fun artistAlbums(artistId: String): List<LibAlbum>

    suspend fun track(id: String): LibTrack?
    suspend fun album(id: String): LibAlbum?
    suspend fun artist(id: String): LibArtist?
    suspend fun playlist(id: String): LibPlaylist?

    //update database with new data
    //if an item with the same id is already present it will update its information
    //else it will create a new entry in the database

    suspend fun updateTracks(tracks: List<LibTrack>)
    suspend fun updateAlbums(albums: List<LibAlbum>)
    suspend fun updateArtists(artists: List<LibArtist>)
    suspend fun updatePlaylists(playlists: List<LibPlaylist>)

    suspend fun updateTrack(track: LibTrack) = updateTracks(listOf(track))
    suspend fun updateAlbum(album: LibAlbum) = updateAlbums(listOf(album))
    suspend fun updateArtist(artist: LibArtist) = updateArtists(listOf(artist))
    suspend fun updatePlaylist(playlist: LibPlaylist) = updatePlaylists(listOf(playlist))

    suspend fun updatePlaylistContent(playlist: LibPlaylist, tracks: List<LibTrack>)

    //these will be added later (not relevant for the moment)
//    suspend fun setRating(trackId: String, rating: Int)
//    suspend fun setStarred(id: String, starred: Boolean)
//
//    /** [timestamp] is time since the Unix epoch. */
//    suspend fun scrobble(trackId: String, timestamp: Duration)
}
