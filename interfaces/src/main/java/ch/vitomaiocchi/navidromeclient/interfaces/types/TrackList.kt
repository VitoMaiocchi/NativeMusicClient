package ch.vitomaiocchi.navidromeclient.interfaces.types

/*
trackList is an abstract representation of any list of tracks that can be
provided by MediaLibrary. It does not store the list it is only a kind of pointer.
it may point to for example a playlist that is not loaded or cached by MediaSource
 */
sealed class TrackList {
    data class Album(val albumId: String) : TrackList()
    data class Playlist(val playlistId: String) : TrackList()

    /** Every track in the library, ordered by [sortType] and [sortOrder]. */
    data class Library(val sortType: SortType, val sortOrder: SortOrder) : TrackList()

    /**
     * No list. What the queue holds before anything has been played, since a
     * TrackList is the list playback was started from and there is no such list yet.
     */
    data object Empty : TrackList()
}