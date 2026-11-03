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
import ch.vitomaiocchi.navidromeclient.player.session.SessionRegistry

class PlayerSessionService : MediaSessionService() {

    private val notificationListener = object : Listener {
        override fun onForegroundServiceStartNotAllowedException() {
            Log.w(TAG, "not allowed to promote the media session service to the foreground")
        }
    }

    override fun onCreate() {
        super.onCreate()
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS)
        setListener(notificationListener)
        if (SessionRegistry.current() == null) {
            try {
                SessionRegistry.recover?.invoke()
            } catch (e: Exception) {
                Log.w(TAG, "could not restore the media session", e)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        SessionRegistry.current()

    override fun onDestroy() {
        clearListener()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = SessionRegistry.current()
        if (session == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!isSessionAdded(session)) {
            try {
                addSession(session)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "media session is no longer attachable", e)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val result = super.onStartCommand(intent, flags, startId)
        triggerNotificationUpdate()
        return result
    }

    companion object {
        private const val TAG = "PlayerSessionService"

        fun stop(context: Context) {
            context.stopService(Intent(context, PlayerSessionService::class.java))
        }

        fun start(context: Context) {
            val intent = Intent(context, PlayerSessionService::class.java)
            try {
                context.startService(intent)
            } catch (e: IllegalStateException) {
                try {
                    context.startForegroundService(intent)
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "could not start the media session service", e)
                }
            }
        }
    }
}
