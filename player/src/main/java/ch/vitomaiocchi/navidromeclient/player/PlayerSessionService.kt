/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The MediaSessionService the system binds to for notification, lock-screen and Bluetooth controls.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class PlayerSessionService : MediaSessionService() {

    override fun onCreate() {
        super.onCreate()
        PlaybackHost.playerOrCreate()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        SessionRegistry.current()

    override fun onDestroy() {
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = SessionRegistry.current()
        if (session == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        addSession(session)
        return super.onStartCommand(intent, flags, startId)
    }

    companion object {
        private const val TAG = "PlayerSessionService"

        fun start(context: Context) {
            try {
                context.startService(Intent(context, PlayerSessionService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "could not start the media session service", e)
            }
        }
    }
}
