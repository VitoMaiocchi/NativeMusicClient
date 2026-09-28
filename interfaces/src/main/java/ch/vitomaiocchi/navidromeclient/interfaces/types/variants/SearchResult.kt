package ch.vitomaiocchi.navidromeclient.interfaces.types.variants

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track

sealed interface SearchResult {
    data class TrackResult(val track: Track) : SearchResult
    data class AlbumResult(val album: Album) : SearchResult
    data class ArtistResult(val artist: Artist) : SearchResult
    data class PlaylistResult(val playlist: Playlist) : SearchResult
}