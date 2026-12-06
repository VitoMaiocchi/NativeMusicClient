package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Progress
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlinx.coroutines.flow.StateFlow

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
 *
 * play(trackList, index, track) starts track immediately without waiting for the tracklist.
 * index is needed because a tracklist can contain the same track multiple times.
 * play replaces the context and passive queue. The active queue is kept.
 * The passive queue is a frozen window of about 100 upcoming tracks of the context.
 * It must not change when the library changes. The rest of the context is loaded
 * when the window runs out. The queue must survive restarts and starting offline.
 *
 * progress must update on seek, track change and state change, also while paused.
 * Scrobbling and persistence must not depend on anyone collecting progress.
 */

interface Player {
    val state: StateFlow<PlayerState>
    val currentTrack: StateFlow<Track?>

    val progress: StateFlow<Progress>
    fun seekTo(position: Duration)

    fun play(trackList: TrackList, index: Int, track: Track)
    fun play()
    fun pause()
    fun next()
    fun previous()

    val queue: StateFlow<Queue>

    //adds the track at the end of the active queue
    fun queueAdd(track: Track)

    /**
     * Queue edits use QueueItem.uid. Unknown uids are ignored.
     * queueMove places the item after the item with uid after in the active or passive queue.
     * after = null places it first.
     */
    fun queueMove(uid: Long, active: Boolean, after: Long?)
    fun queueRemove(uid: Long)
    fun skipTo(uid: Long)

    //loads more of the context into the passive queue
    fun extendQueue()
}
