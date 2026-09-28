package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import kotlinx.coroutines.flow.Flow

interface ImageSource {
    fun coverArt(track: Track, size: Int): Flow<CoverArt>
    fun coverArt(album: Album, size: Int): Flow<CoverArt>
    fun coverArt(artist: Artist, size: Int): Flow<CoverArt>
    fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt>
}
