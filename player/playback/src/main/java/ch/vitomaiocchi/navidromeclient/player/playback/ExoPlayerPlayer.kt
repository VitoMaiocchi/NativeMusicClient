/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Player implementation on ExoPlayer with MediaSession, notification, foreground service and scrobbling on one player thread.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Progress
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration

class ExoPlayerPlayer(
    context: Context,
    library: MediaLibrary,
    queue: PlayerQueue,
    store: PlayerStore,
) : Player {
    override val state: StateFlow<PlayerState> get() = TODO()
    override val currentTrack: StateFlow<Track?> get() = TODO()

    override val progress: StateFlow<Progress> get() = TODO()
    override fun seekTo(position: Duration): Unit = TODO()

    override fun play(trackList: TrackList, index: Int, track: Track): Unit = TODO()
    override fun play(): Unit = TODO()
    override fun pause(): Unit = TODO()
    override fun next(): Unit = TODO()
    override fun previous(): Unit = TODO()

    override val queue: StateFlow<Queue> get() = TODO()

    override fun queueAdd(track: Track): Unit = TODO()
    override fun queueMove(uid: Long, active: Boolean, after: Long?): Unit = TODO()
    override fun queueRemove(uid: Long): Unit = TODO()
    override fun skipTo(uid: Long): Unit = TODO()

    override fun extendQueue(): Unit = TODO()
}
