/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces.types

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList

data class PersistedQueue(
    val trackList: TrackList, //tracklist the Queue is based on
    val current: Track?, //currently playing track (can be null)
    val history: List<QueueSlice>,
    val activeQueue: List<QueueSlice>, //user queue. Played before passiveQueue.
    val passiveQueue: List<QueueSlice>, //the rest of the tracklist
)