package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

/**
 * Implementation Requirements:
 *
 * offline must be kept up to date.
 * any track that is downloaded in the offline audio cache must have offline set to true.
 * any track that is partially or not downloaded must have offline set to false.
 */

interface MediaLibrary {
    //true of offline; false if online; will update according to network status
    fun offline(): Flow<Boolean>

    //actual media library
    fun <T: MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>>
    fun <T: MediaItem> getItem(id: String): Flow<T?>
    fun <T: MediaItem> refresh(list: AbstractList<T>)

    //timestamp is time since the Unix epoch.
    suspend fun scrobble(track: Track, timestamp: Duration)
    suspend fun setRating(item: MediaItem, rating: Int)
    suspend fun setStarred(item: MediaItem, starred: Boolean)

    //Media Sources
    fun coverArt(item: MediaItem, size: Int): Flow<CoverArt>
    fun audioSource(track: Track): AudioSource

    //Offline Audio Cache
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
}
