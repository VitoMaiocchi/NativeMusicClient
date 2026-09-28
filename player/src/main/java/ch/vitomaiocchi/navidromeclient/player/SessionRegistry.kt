package ch.vitomaiocchi.navidromeclient.player

import androidx.media3.session.MediaSession

/**
 * In-process hand-off of the live [MediaSession] from the engine that owns it to
 * the [PlayerSessionService] the system binds to.
 *
 * The app is single-process, so the engine and the service can share one object
 * through this holder rather than the service owning the session or a binder.
 * The engine publishes when it builds the session and re-publishes on playback
 * transport, so a service that was stopped and started again finds it again; the
 * engine clears the holder when it releases the session, which is the only side
 * that owns its lifetime.
 */
object SessionRegistry {

    @Volatile
    private var session: MediaSession? = null

    /** Publishes [session] as the one to serve. Idempotent. */
    fun publish(session: MediaSession) {
        this.session = session
    }

    /** The session to serve, or null while none is published. */
    fun current(): MediaSession? = session

    /** Drops whatever is published. Only ever one session exists in the process. */
    fun clear() {
        session = null
    }
}
