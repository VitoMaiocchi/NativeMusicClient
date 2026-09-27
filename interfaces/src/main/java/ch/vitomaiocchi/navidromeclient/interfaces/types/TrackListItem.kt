package ch.vitomaiocchi.navidromeclient.interfaces.types

/*
A pointer to one track in a list, not the track itself. MediaLibrary hands these
out instead of loading a whole list, and the player reuses the same type for the
rows the user queued and for the rows still to come from the tracklist, so the ui
sees one row type no matter where a row came from.
 */
interface TrackListItem {
    /**
     * Identity of this occurrence, not of the track.
     *
     * The same track can sit in a list more than once, so Track.id cannot address
     * a single row; this can. It stays the same for as long as the item stays
     * where it is, so it is safe as a list key - which is what lets a row survive
     * insertions and reorders elsewhere in the queue.
     */
    val id: String

    /**
     * Resolves the track this row stands for, or null if it no longer exists.
     * May read from cache or network, hence suspend; cancelling the calling
     * coroutine cancels the work.
     *
     * Deliberately not a Flow. A cold Flow re-runs its body for every collector,
     * so a row that recomposes would re-fetch the track each time. A row's track
     * is not expected to change once resolved.
     */
    suspend fun fetch(): Track?
}