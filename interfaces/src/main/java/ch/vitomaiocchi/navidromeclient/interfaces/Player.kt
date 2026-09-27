package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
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
    fun play()
    fun pause()
    fun next()
    fun previous()

    //Queue stuff
    /** The queue as the ui sees it: the current row, then the two upcoming sections. */
    val queue: Flow<Queue>
    fun queueAdd(track: Track)
    /*
    Remaining queue work:
    - queueRemove, and reorder. The ui shows one flat list (current, then
      activeQueue, then passiveQueue) and drags over that, so a move has to be
      mapped back onto the two lists. Undecided: whether dragging a passiveQueue
      row into the active queue pins it there or is rejected.
    - The 3 sections are already in Queue, and every row has an id, so the ui can
      key rows and can tell the last activeQueue row from the first passiveQueue
      row by position.
     */
}