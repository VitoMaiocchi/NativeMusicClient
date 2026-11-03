/*
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
*/

package ch.vitomaiocchi.navidromeclient.player.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration

/**
 * Everything that has to survive process death.
 *
 * [queue] is opaque to the store: the playback implementation encodes it and is
 * the only reader. [position] is the position inside the current track.
 */
data class StoredPlayback(
    val queue: String,
    val trackList: TrackList,
    val position: Duration,
    val playWhenReady: Boolean,
)

/**
 * Persistence seam for [StoredPlayback]. Implementations must never throw on read:
 * a missing, corrupt or outdated payload is reported as null.
 */
interface PlaybackStore {

    fun load(): StoredPlayback?

    /** Must not block the caller on disk for more than a few milliseconds. */
    fun save(playback: StoredPlayback)

    object None : PlaybackStore {
        override fun load(): StoredPlayback? = null

        override fun save(playback: StoredPlayback) = Unit
    }
}
