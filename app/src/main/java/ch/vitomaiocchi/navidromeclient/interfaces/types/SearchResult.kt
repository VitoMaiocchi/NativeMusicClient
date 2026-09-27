package ch.vitomaiocchi.navidromeclient.interfaces.types

sealed interface SearchResult {
    data class TrackResult(val track: Track) : SearchResult
    data class AlbumResult(val album: Album) : SearchResult
    data class ArtistResult(val artist: Artist) : SearchResult
    data class PlaylistResult(val playlist: Playlist) : SearchResult
}