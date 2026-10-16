package ch.vitomaiocchi.navidromeclient.interfaces.types.variants

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track

sealed interface AbstractList<out T: MediaItem>

sealed interface TrackList : AbstractList<Track> {
    data class Album(val albumId: String) : TrackList
    data class Playlist(val playlistId: String) : TrackList
    data class Library(
        val sortType: SortType,
        val sortOrder: SortOrder,
        val query: String
    ) : TrackList
    data object Empty : TrackList
}

sealed interface ArtistList : AbstractList<Artist> {
    data class Library(
        val sortType: SortType,
        val sortOrder: SortOrder,
        val query: String
    ) : ArtistList
}

sealed interface AlbumList : AbstractList<Album> {
    data class Artist(val artistId: String) : AlbumList
    data class Library(
        val sortType: SortType,
        val sortOrder: SortOrder,
        val query: String
    ) : AlbumList
}

data object PlaylistList : AbstractList<Playlist>