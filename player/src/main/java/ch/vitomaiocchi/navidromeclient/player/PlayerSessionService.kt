package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * The service the system binds to for the notification, lock-screen and
 * Bluetooth controls, and the thing that keeps playback alive when the screen
 * goes away.
 *
 * It is what builds - or adopts - the process's one player, through
 * [PlaybackHost]. A foreground media service is not frozen like a stopped
 * activity is, so hosting playback behind it is what lets the music keep going
 * while the app is in the background. The player object itself is process-scoped
 * because the ui drives it in-process (see [PlaybackHost]); the service is its
 * lifecycle owner and the platform's handle on it.
 *
 * A [MediaSessionService] only creates the notification once it knows about a
 * session, which normally happens when a `MediaController` binds. Nothing binds
 * here (the app talks to the player in-process), so the engine starts this
 * service when playback begins and [onStartCommand] registers the session it
 * published. From then on the base class runs the notification and the foreground
 * service.
 *
 * Declared in `:app`'s manifest under the
 * `androidx.media3.session.MediaSessionService` action.
 */
class PlayerSessionService : MediaSessionService() {

    override fun onCreate() {
        super.onCreate()
        // Build the player here, so the service is what owns and hosts playback.
        // Idempotent: the app may already have built it (or build it next), and
        // build-once means both get the same object.
        PlaybackHost.playerOrCreate()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        SessionRegistry.current()

    override fun onDestroy() {
        // The player is deliberately not released here. It is process-scoped and
        // shared with the ui (see [PlaybackHost]), while this service can stop and
        // be recreated under the ui's feet - after its paused-foreground timeout,
        // say. Releasing it would strand that ui on a dead engine; it lives until
        // the process does.
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The engine starts us when playback begins; hand the base class the
        // session it published so it can post the notification. Idempotent, and
        // the media-button path in the base class calls onGetSession itself.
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

        /**
         * Starts the service so it hosts the player for the whole process, before
         * anything is playing. Best-effort: a platform that refuses the start (the
         * app is already in the background) simply means playback starts it later.
         */
        fun start(context: Context) {
            try {
                context.startService(Intent(context, PlayerSessionService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "could not start the media session service", e)
            }
        }
    }
}
