package ch.vitomaiocchi.navidromeclient.interfaces.types.opaque

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList

data class Queue(
    val current: TrackListItem?,

    /** Rows the user queued. Played before [passiveQueue]. */
    val activeQueue: List<TrackListItem>,

    /** Autoplay: the rest of the tracklist, in tracklist order. */
    val passiveQueue: List<TrackListItem>,

    val trackList: TrackList,
)