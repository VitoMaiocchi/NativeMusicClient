package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import kotlinx.coroutines.flow.Flow

/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

/**
 * Implementation Requirements:
 *
 * Cover Art should have offline caching
 * The covers for all offline tracks/albums/artists/playlists should be cached permanently
 * A offline cache of audio files must be kept according to the specifications supplied by
 * setOffline cache.
 * By default, the offline cache is empty.
 */
interface MediaSources {
    fun coverArt(item: MediaItem, size: Int): Flow<CoverArt>

    fun audioSource(track: Track): AudioSource

    /**
     *  Defines the priority of cached audio files.
     *  The first item in the list gets filled first.
     *  the Int in sizes Pair means the max amount of items,
     *  for example max amount of top albums to download.
     *  globalMax tells the maximal space that can be used in MB
     */
    fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int)

    /**
     * This just shows the space used, for each Abstract list
     * the first Int is the amount of items downloaded
     * and the second Int is the space in MB used.
     * Items That are already required from previous item in list
     * are not included in the space used (but included in the item count).
     */
    fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>>

    /**
     * Track: currently downloading (null if nothing is downloading)
     * Int: count of current tracks
     * Int: total tracks downloading
     */
    fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>>

    /** Returns True if the track audio is fully downloaded */
    fun isAvailableOffline(track: Track): Boolean
}
