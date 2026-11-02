package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow

/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

/**
 * Implementation Requirements:
 *
 * Player provides Audio Playback and a Track Queue.
 * Player must create the Android Player notifications with accurate metadata.
 * The player Queue and State must be persistent across App restarts.
 * The Playback must not stop unless manually paused even when running in the background.
 * The Player implementation is guaranteed access to a functioning implementation of MediaLibrary.
 * The Player must not break even with an unstable internet connection.
 * When MediaLibrary signal offline status Player should not try to play tracks that are not
 * available offline. Instead, it should keep them in the passive/active queue until internet
 * connection is restored.
 * Player should keep a small audio cache to guarantee smooth playback of non-offline tracks.
 */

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
