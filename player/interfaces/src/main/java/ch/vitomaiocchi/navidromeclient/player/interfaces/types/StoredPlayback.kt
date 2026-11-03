/*
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
*/

package ch.vitomaiocchi.navidromeclient.player.interfaces.types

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
