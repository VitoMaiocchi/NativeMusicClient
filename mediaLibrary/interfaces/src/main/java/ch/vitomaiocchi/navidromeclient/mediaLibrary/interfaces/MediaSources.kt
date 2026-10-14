package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import kotlinx.coroutines.flow.Flow

/**
 * The source half of the public `MediaLibrary`: how a cover id becomes something
 * the app can draw, and how a track becomes something it can play. It is the seam
 * the library logic sees, so it never learns that covers come from Coil or that
 * audio is a url - only that asking for one yields a [CoverArt] or an [AudioSource].
 *
 * Implemented by `:mediaLibrary:mediaSources`, wired in by the `:mediaLibrary`
 * composition root. Cover art is a [Flow] that emits `Loading` then a result; the
 * audio source for a track is a single answer.
 */
interface MediaSources {
    fun coverArt(coverArt: String, size: Int): Flow<CoverArt>

    fun audioSource(track: Track): AudioSource
}
