package ch.vitomaiocchi.navidromeclient.interfaces.types.variants

/** Names a list of tracks in the library without holding it. */
sealed interface TrackList {
    data class Album(val albumId: String) : TrackList
    data class Playlist(val playlistId: String) : TrackList
    data class Library(val sortType: SortType, val sortOrder: SortOrder) : TrackList
    data object Empty : TrackList
}
