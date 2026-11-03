/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
In-process hand-off of the live MediaSession from the engine to the service.
*/

package ch.vitomaiocchi.navidromeclient.player

import androidx.media3.session.MediaSession

object SessionRegistry {

    @Volatile
    private var session: MediaSession? = null

    fun publish(session: MediaSession) {
        this.session = session
    }

    fun current(): MediaSession? = session

    fun clear(session: MediaSession) {
        if (this.session === session) this.session = null
    }
}
