package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track

sealed interface LibSearchResult {
    data class TrackResult(val track: Track) : LibSearchResult
    data class AlbumResult(val album: Album) : LibSearchResult
    data class ArtistResult(val artist: Artist) : LibSearchResult
    data class PlaylistResult(val playlist: Playlist) : LibSearchResult
}