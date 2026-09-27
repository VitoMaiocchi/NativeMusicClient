package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlinx.coroutines.flow.Flow

interface ImageSource {
    /** [size] is the longest edge in pixels; the bitmap comes back downsampled to it. */
    fun coverArt(track: Track, size: Int): Flow<CoverArt>
    fun coverArt(album: Album, size: Int): Flow<CoverArt>
    fun coverArt(artist: Artist, size: Int): Flow<CoverArt>
    fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt>
}
