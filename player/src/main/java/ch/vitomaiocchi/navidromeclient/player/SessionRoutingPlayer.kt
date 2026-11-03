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

    private var cachedBase: Player.Commands? = null
    private var cachedCommands: Player.Commands? = null

    override fun getAvailableCommands(): Player.Commands {
        val base = super.getAvailableCommands()
        val cached = cachedCommands
        if (cached != null && cachedBase === base) return cached
        return base.buildUpon()
            .addAll(*SEEK_COMMANDS)
            .build()
            .also {
                cachedBase = base
                cachedCommands = it
            }
    }

    override fun play() {
        controls.onPlay()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) controls.onPlay() else controls.onPause()
    }

    override fun pause() {
        controls.onPause()
    }

    override fun stop() {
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

    override fun seekBack() {
        controls.onSeekTo((currentPosition - seekBackIncrement).coerceAtLeast(0))
    }

    override fun seekForward() {
        controls.onSeekTo(currentPosition.coerceAtLeast(0) + seekForwardIncrement)
    }

    private companion object {
        val SEEK_COMMANDS = intArrayOf(
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        )
    }
}
