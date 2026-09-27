package ch.vitomaiocchi.navidromeclient.interfaces.types

data class Queue(
    val current: TrackListItem?,

    /** Rows the user queued. Played before [passiveQueue]. */
    val activeQueue: List<TrackListItem>,

    /** Autoplay: the rest of the tracklist, in tracklist order. */
    val passiveQueue: List<TrackListItem>,

    val trackList: TrackList,
) {
    /** All rows in display order: [current], then [activeQueue], then [passiveQueue]. */
    val items: List<TrackListItem>
        get() = buildList(1 + activeQueue.size + passiveQueue.size) {
            current?.let(::add)
            addAll(activeQueue)
            addAll(passiveQueue)
        }
}
