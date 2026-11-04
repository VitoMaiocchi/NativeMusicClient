/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Translates the system transport commands into calls on the playback implementation.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import androidx.media3.common.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import kotlin.time.Duration.Companion.milliseconds

internal class SessionTransport(private val playback: ch.vitomaiocchi.navidromeclient.interfaces.Player) {

    fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) playback.play() else playback.pause()
    }

    fun prepare(state: PlayerState) {
        if (state == PlayerState.PAUSED || state == PlayerState.STOPPED) playback.play()
    }

    fun stop() {
        playback.pause()
    }

    fun seek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int, currentIndex: Int) {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            -> playback.next()

            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            -> playback.previous()

            Player.COMMAND_SEEK_TO_MEDIA_ITEM -> if (mediaItemIndex == currentIndex) {
                playback.seekTo(positionMs.coerceAtLeast(0).milliseconds)
            }

            else -> playback.seekTo(positionMs.coerceAtLeast(0).milliseconds)
        }
    }
}
