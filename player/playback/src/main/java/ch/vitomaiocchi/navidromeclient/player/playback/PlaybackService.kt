/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Foreground MediaSessionService that exposes the MediaSession of the running ExoPlayerPlayer to the system and the notification.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class PlaybackService : MediaSessionService() {
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        PlaybackSessionHolder.session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = PlaybackSessionHolder.session?.player
        if (player == null || !player.isPlaying) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }
}
