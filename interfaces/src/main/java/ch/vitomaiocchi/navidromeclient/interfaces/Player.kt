package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow

interface Player {
    val state: Flow<PlayerState>
    val currentTrack: Flow<Track?>

    val position: Flow<Duration>
    val duration: Flow<Duration>
    fun seekTo(position: Duration)

    fun play(trackList: TrackList, index: Int)
    fun play()
    fun pause()
    fun next()
    fun previous()

    val queue: Flow<Queue>

    fun queueAdd(track: Track)

    /**
    For Move and Remove the indices work as follows:
     index 0 - activeQueue.length -> activeQueue
     index activeQueue.length - activeQueue.length + passiveQueue.length -> passiveQueue
     */
    fun queueMove(from: Int, to: Int)
    fun queueRemove(index: Int)
}
