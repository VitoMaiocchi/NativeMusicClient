package ch.vitomaiocchi.navidromeclient.player

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * The service the system binds to for the notification, lock-screen and
 * Bluetooth controls. It does not own the session - the engine that drives
 * playback does (see [SessionRegistry]) - so the queue stays in exactly one
 * place while still giving the platform a real [MediaSession] to drive.
 *
 * Declared in `:app`'s manifest under the
 * `androidx.media3.session.MediaSessionService` action.
 */
class PlayerSessionService : MediaSessionService() {

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        SessionRegistry.current()

    override fun onDestroy() {
        SessionRegistry.clear()
        super.onDestroy()
    }
}
