package ch.vitomaiocchi.navidromeclient.interfaces.types.opaque

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList

data class QueueItem(
    val uid: Long, //unique per queue entry. stays the same when moved
    val track: Track,
)

data class Queue(
    val context: TrackList, //tracklist the passive queue is based on
    val current: QueueItem?, //currently playing (can be null)
    val active: List<QueueItem>, //user queue. Played before passive. Survives play(trackList)
    val passive: List<QueueItem>, //next tracks of the context. Replaced by play(trackList)
    val passiveHasMore: Boolean, //context continues after passive
    val passiveRemaining: Int = 0, //context tracks after passive that are not loaded yet
)
