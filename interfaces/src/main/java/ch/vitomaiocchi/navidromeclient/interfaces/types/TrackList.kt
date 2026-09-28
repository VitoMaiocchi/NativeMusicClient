package ch.vitomaiocchi.navidromeclient.interfaces.types

/** Names a list of tracks in the library without holding it. */
sealed interface TrackList {
    data class Album(val albumId: String) : TrackList
    data class Playlist(val playlistId: String) : TrackList
    data class Library(val sortType: SortType, val sortOrder: SortOrder) : TrackList
    /** The tracks the user starred, newest first. */
    data object Starred : TrackList
    data object Empty : TrackList
}
