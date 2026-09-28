package ch.vitomaiocchi.navidromeclient.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * The [Player] the [androidx.media3.session.MediaSession] drives. It forwards
 * everything to the engine's ExoPlayer except the transport, which becomes a
 * [MediaControls] call, so the system talks to the queue rather than to a
 * one-item playlist.
 *
 * The available commands are widened with the previous/next commands: the engine
 * holds exactly one [androidx.media3.common.MediaItem], so ExoPlayer would
 * otherwise report that there is nowhere to skip to and the notification's skip
 * buttons would not appear.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class SessionRoutingPlayer(
    player: Player,
    private val controls: MediaControls,
) : ForwardingPlayer(player) {

    private val commands: Player.Commands = super.getAvailableCommands()
        .buildUpon()
        .addAll(
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        )
        .build()

    override fun getAvailableCommands(): Player.Commands = commands

    override fun play() {
        controls.onPlay()
    }

    override fun pause() {
        controls.onPause()
    }

    override fun seekTo(positionMs: Long) {
        controls.onSeekTo(positionMs)
    }

    override fun seekToNext() {
        controls.onSeekToNext()
    }

    override fun seekToNextMediaItem() {
        controls.onSeekToNext()
    }

    override fun seekToPrevious() {
        controls.onSeekToPrevious()
    }

    override fun seekToPreviousMediaItem() {
        controls.onSeekToPrevious()
    }
}
