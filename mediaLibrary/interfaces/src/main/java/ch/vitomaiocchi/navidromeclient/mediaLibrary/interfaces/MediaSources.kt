package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import kotlinx.coroutines.flow.Flow

/**
 * The source half of the public `MediaLibrary`: how an entity becomes something
 * the app can draw, and how a track becomes something it can play. It is the seam
 * the library logic sees, so it never learns that covers come from Coil or that
 * audio is a url - only that asking for one yields a [CoverArt] or an [AudioSource].
 *
 * Implemented by `:mediaLibrary:mediaSources`, wired in by the `:mediaLibrary`
 * composition root. Cover art is a [Flow] that emits `Loading` then a result; the
 * audio source for a track is a single answer.
 *
 * The whole entity is handed over rather than just its cover id, because the kind
 * of entity is part of what the cover is: a playlist cover is minted by the server
 * per request, so it is asked for at one size whatever slot it fills.
 */
interface MediaSources {
    fun coverArt(item: MediaItem, size: Int): Flow<CoverArt>

    fun audioSource(track: Track): AudioSource

    // The offline audio cache. The source half owns the audio it can download, so
    // it also reports the cache the public MediaLibrary exposes.
    fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int)

    fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>>

    fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>>
}
