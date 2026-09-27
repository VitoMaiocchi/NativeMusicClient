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
     * a single row; this can. Two rows holding the same track must carry
     * different ids.
     *
     * This is the ui's list key: it is passed to LazyColumn's item key and to the
     * reorder library's ReorderableItem, which reads the key back to know which
     * row is being dragged. So it must be unique within the list it belongs to,
     * and must stay the same for a row across emissions - a row whose id changes
     * is a different row as far as Compose and drag-and-drop are concerned.
     *
     * Reordering does not use it. A move is expressed as positions, because a
     * drag reports positions; the id exists so rows can be told apart while
     * rendering.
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