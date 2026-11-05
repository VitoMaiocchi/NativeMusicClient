/*
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
*/

package ch.vitomaiocchi.navidromeclient.player.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.StoredPlayback
import kotlin.time.Duration

/**
 * Persistence seam for [StoredPlayback]. Implementations must never throw on read:
 * a missing, corrupt or outdated payload is reported as null.
 *
 * Writing is split in two because the two parts change at very different rates:
 * the queue changes rarely and is expensive to encode, the state changes constantly
 * and is tiny. [saveState] must never touch or re-encode the queue.
 * Both must not block the caller on disk for more than a few milliseconds.
 */
interface PlaybackStore {

    fun load(): StoredPlayback?

    /**
     * Call only when the queue content or the tracklist changes (play, add, move,
     * remove). Callers should debounce bursts of changes.
     */
    fun saveQueue(queue: String, trackList: TrackList)

    /**
     * Cheap. Call at most every few seconds while playing, plus on pause, stop and
     * when the app is removed. Never call per position tick.
     */
    fun saveState(position: Duration, playWhenReady: Boolean)

    object None : PlaybackStore {
        override fun load(): StoredPlayback? = null

        override fun saveQueue(queue: String, trackList: TrackList) = Unit

        override fun saveState(position: Duration, playWhenReady: Boolean) = Unit
    }
}