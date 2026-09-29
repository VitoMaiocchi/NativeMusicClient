package ch.vitomaiocchi.navidromeclient.interfaces.types.opaque

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList

data class Queue(
    val trackList: TrackList, //tracklist the Queue is based on
    val current: Track?, //currently playing track (can be null)
    val activeQueue: LazyList<Track>, //user queue. Played before passiveQueue.
    val passiveQueue: LazyList<Track>, //the rest of the tracklist
)