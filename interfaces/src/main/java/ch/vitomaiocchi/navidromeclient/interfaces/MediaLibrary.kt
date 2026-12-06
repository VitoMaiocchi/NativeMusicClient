package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration

/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

/**
 * Implementation Requirements:
 *
 * offlineTracks must be kept up to date. It contains the ids of all tracks that are
 * fully downloaded in the offline audio cache. Partially downloaded tracks are not included.
 *
 * A LazyList is an immutable snapshot. Changes arrive as a new emission of getList.
 * The whole library must never be synced at once.
 * Data that is currently observed must be revalidated with the server when it is shown
 * (if older than a short time) and when the app returns to the foreground.
 * Starred and ratings must be refreshed separately and cheaply, so changes made
 * on other clients show up within seconds.
 * Local changes (setRating, setStarred) must show up in all emitted data immediately.
 */

interface MediaLibrary {
    val connection: StateFlow<Connection>
    //ids of tracks that are available offline
    val offlineTracks: StateFlow<Set<String>>

    //actual media library
    fun <T: MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>>
    fun getTrack(id: String): Flow<Track?>
    fun getAlbum(id: String): Flow<Album?>
    fun getArtist(id: String): Flow<Artist?>
    fun getPlaylist(id: String): Flow<Playlist?>
    //returns false if the refresh failed
    suspend fun <T: MediaItem> refresh(list: AbstractList<T>): Boolean

    //timestamp is time since the Unix epoch.
    suspend fun scrobble(track: Track, timestamp: Duration)
    suspend fun setRating(item: MediaItem, rating: Int)
    suspend fun setStarred(item: MediaItem, starred: Boolean)

    //Media Sources
    //coverArtId is MediaItem.coverArt. a blank coverArtId is Missing
    fun coverArt(coverArtId: String, size: Int): Entry<CoverArt>
    suspend fun audioSource(track: Track): AudioSource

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
