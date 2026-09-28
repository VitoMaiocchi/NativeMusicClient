package ch.vitomaiocchi.navidromeclient.player

import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * The service the system binds to for the notification, lock-screen and
 * Bluetooth controls. It does not own the session - the engine that drives
 * playback does (see [SessionRegistry]) - so the queue stays in exactly one
 * place while still giving the platform a real [MediaSession] to drive.
 *
 * A [MediaSessionService] only creates the notification once it knows about a
 * session, which normally happens when a `MediaController` binds. Nothing binds
 * here (the app talks to the player in-process), so the engine starts this
 * service and [onStartCommand] registers the session it published. From then on
 * the base class runs the notification and the foreground service.
 *
 * Declared in `:app`'s manifest under the
 * `androidx.media3.session.MediaSessionService` action.
 */
class PlayerSessionService : MediaSessionService() {

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        SessionRegistry.current()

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
}
