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
    fun queueAdd(track: Track)
    fun getQueue(): Queue
    /*
    also here functionality to reorder track
    also provide queue with paging thing (ie the queue can be infinite long theoretically).
    add functionality for queue to reorder in ui ie add some key in case one track is in the queue
    multiple times.
    the queue should be divided into 3 sections:
    - currently playing (only one track) not reorderable
    - active queue
    - autoplay ie playing just whatever is in the tracklist
    when reordering it should be clear if something is the last item of active queue
    or first item of autoplay
     */
}