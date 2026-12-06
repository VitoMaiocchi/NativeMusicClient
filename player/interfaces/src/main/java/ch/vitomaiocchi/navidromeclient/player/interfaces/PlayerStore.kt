/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces

import ch.vitomaiocchi.navidromeclient.player.interfaces.types.Persisted
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue

/**
 * Player Store saves the state to disk.
 * The save calls never block. Writes are combined and done in the background.
 * The last write wins.
 */

interface PlayerStore {
    fun saveQueue(queue: PersistedQueue)
    fun savePlayback(playback: PersistedPlayback)

    //called once on startup
    suspend fun load(): Persisted
}
