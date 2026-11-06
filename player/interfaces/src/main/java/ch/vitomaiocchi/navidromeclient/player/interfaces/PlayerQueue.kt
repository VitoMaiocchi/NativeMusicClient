/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlinx.coroutines.flow.StateFlow

/**
 * Any Implementation of PlayerQueue will get access to PlayerStore.
 * PlayerQueue is responsible for restoring Queue state from PlayerStore
 * on creation and saving its state when the queue changes.
 * PlayerQueue must absolutely avoid materializing fully tracklists.
 * Instead, it should use a slice representation internally (and for store)
 */

interface PlayerQueue {
    val queue: StateFlow<Queue>

    fun play(trackList: TrackList, index: Int, offline: Boolean = false)
    fun next(offline: Boolean = false)
    fun previous(offline: Boolean = false)

    /**
    For Move and Remove the indices work as follows:
    index 0 - activeQueue.length -> activeQueue
    index activeQueue.length - activeQueue.length + passiveQueue.length -> passiveQueue
     */
    fun move(from: Int, to: Int)
    fun remove(index: Int)
    fun add(track: Track)
}

