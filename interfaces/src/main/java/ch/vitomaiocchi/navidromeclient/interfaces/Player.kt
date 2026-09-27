package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow

/*
Player it responsible for Playing Music, Managing the Queue, Keeping a persistent
cache of Audio Files, and displaying the Android Media controls.
It may get track covers form Image Source and audio urls from MediaLibrary
 */

interface Player {
    // Live state, so the ui can track it and update.
    val state: Flow<PlayerState>
    val currentTrack: Flow<Track?>

    // Time in the currently playing track. The end time is read from the audio
    // file, not from Track metadata.
    val position: Flow<Duration>
    val duration: Flow<Duration>
    fun seekTo(position: Duration)

    //basics
    fun play(trackList: TrackList, index: Int)
    /** Resumes the queue. Does nothing when there is nothing to resume. */
    fun play()
    fun pause()
    fun next()
    fun previous()

    //Queue stuff
    /** The queue as the ui sees it: the current row, then the two upcoming sections. */
    val queue: Flow<Queue>

    /**
     * Appends [track] to the active queue, so it plays once what is already queued
     * has run out, and before autoplay reaches the rest of the tracklist.
     */
    fun queueAdd(track: Track)

    /**
     * Moves a row within the flat list the ui shows: [from] and [to] are indices
     * into [Queue.items], so a reorder callback's indices can be forwarded as they
     * are. Index 0 is the current row, and is fixed - moving to or from it is
     * ignored, since what is playing cannot be reordered.
     *
     * Dragging a passiveQueue row up into the active queue pins it there - it stops
     * being a position in the tracklist and becomes a track the user chose, so it
     * plays before the rest of the tracklist and no longer follows that list's order.
     *
     * The move is taken into account before the next emission of [queue], so the
     * list the ui redraws from already has the new order. The id on [TrackListItem]
     * stays put through the move; it is a rendering key, not a position.
     */
    fun queueMove(from: Int, to: Int)

    /**
     * Removes one row from the queue, identified by [TrackListItem.id].
     *
     * Addressed by id rather than by position because a removal targets a single
     * row the user picked - and the ui already holds that row's id, since it uses
     * it as the list key.
     */
    fun queueRemove(itemId: String)
}
