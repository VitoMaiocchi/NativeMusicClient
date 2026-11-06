/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces

import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue

/**
 * Player Store saves the state to disk
 * keep the calls minimal to avoid lag.
 * When calling make sure it runs in the background
 * and does not block any essential function.
 */

interface PlayerStore {
    //call when queue changes
    suspend fun saveQueue(queue: PersistedQueue)
    suspend fun loadQueue(): PersistedQueue?

    //call when playback state changes and in regular intervals.
    suspend fun savePlayback(playback: PersistedPlayback)
    suspend fun loadPlayback(): PersistedPlayback?
}