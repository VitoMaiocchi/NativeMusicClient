package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import kotlinx.coroutines.flow.Flow

/**
 * The source half of the public `MediaLibrary`: how a row becomes something the
 * app can draw or play. It is the seam the library logic sees, so it never learns
 * that covers come from Coil or that audio is a url - only that asking for one
 * yields a [CoverArt] or an [AudioSource].
 *
 * Implemented by `:mediaLibrary:mediaSources`, wired in by the `:mediaLibrary`
 * composition root. Two halves: cover art (four entity overloads, each a [Flow]
 * that emits `Loading` then a result) and the audio source for a track.
 */
interface MediaSources {
    fun coverArt(track: Track, size: Int): Flow<CoverArt>
    fun coverArt(album: Album, size: Int): Flow<CoverArt>
    fun coverArt(artist: Artist, size: Int): Flow<CoverArt>
    fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt>

    fun audioSource(track: Track): AudioSource
}
