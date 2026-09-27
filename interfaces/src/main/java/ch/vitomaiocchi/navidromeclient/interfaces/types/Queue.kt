package ch.vitomaiocchi.navidromeclient.interfaces.types

/*
The queue as the ui sees it: what is playing, what the user queued, and what
autoplay will play afterwards. Rows hold no tracks, only lazy pointers, so this
stays cheap to snapshot even when the tracklist behind it has not been loaded.

One row type for all three parts, on purpose: the ui renders the queue as a
single flat list and never has to branch on where a row came from. The current
row and a queued row are drawn by the same code.

Tracks already played are not part of this snapshot. previous() still walks back
through them, but the player remembers them itself and the ui has no use for them.
 */
data class Queue(
    /** The row now playing, or null when playback has stopped. */
    val current: TrackListItem?,

    /** Rows the user queued. Played before [passiveQueue], and reorderable. */
    val activeQueue: List<TrackListItem>,

    /** Autoplay: what plays once [activeQueue] runs out, in tracklist order. */
    val passiveQueue: List<TrackListItem>,

    /** The list playback was started from. */
    val trackList: TrackList,
)