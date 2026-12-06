/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Process-wide holder of the one MediaSession, plus the hook the service uses to rebuild playback after process death.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import androidx.media3.session.MediaSession

object SessionRegistry {

    @Volatile
    private var session: MediaSession? = null

    @Volatile
    var recover: (() -> Unit)? = null

    fun publish(value: MediaSession) {
        session = value
    }

    fun current(): MediaSession? = session

    fun clear(value: MediaSession) {
        if (session === value) session = null
    }
}
