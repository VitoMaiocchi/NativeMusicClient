/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Media3 Player that routes transport commands to the custom queue while forwarding everything else to ExoPlayer.
*/

package ch.vitomaiocchi.navidromeclient.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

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
