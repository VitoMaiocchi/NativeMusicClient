/*
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
*/

package ch.vitomaiocchi.navidromeclient.player.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.Player

/**
 * Owns the Android media session: its timeline, the notification, the service and
 * the transport commands coming back from the system.
 *
 * The host never plays audio itself. It reads [player] for the queue and pushes
 * commands back into it, so the playback implementation stays the single writer.
 *
 * Performance contract: the queue can be huge, so the host must publish only a small
 * window around the current track (about 20 items each side) and never iterate the
 * whole queue. On a queue change it applies only the difference to that window. It
 * must not rebuild the timeline on position ticks or other state changes.
 */
interface SessionHost {

    /** Publishes [player] to the system. Replaces any previous attachment. Must return quickly. */
    fun attach(player: Player)

    /** Detaches the session, stops the service and releases the Media3 objects. */
    fun release()
}