package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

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
}
