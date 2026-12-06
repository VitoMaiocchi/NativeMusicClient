/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.QueueItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue

/**
 * PlayerQueue is pure queue state. No IO, no coroutines and no flows.
 * It is not thread safe and only called from the player thread.
 * Every call must be cheap, the context is never materialized fully.
 * A small history is kept internally for previous().
 */

interface PlayerQueue {
    val queue: Queue

    //start is context[startIndex]. upcoming are the context tracks after start
    fun play(context: TrackList, startIndex: Int, start: Track, upcoming: List<Track>, hasMore: Boolean)
    fun add(track: Track)
    fun move(uid: Long, active: Boolean, after: Long?)
    fun remove(uid: Long)
    fun skipTo(uid: Long): Boolean
    //moves to the first playable track. skipped tracks stay in the queue. false if none is playable
    fun advance(isPlayable: (Track) -> Boolean): Boolean
    fun previous(): Boolean

    //index in the context where the next page starts
    val contextNext: Int
    //id of the track before contextNext. used to detect if the context changed
    val contextAnchor: String?
    fun appendContext(tracks: List<Track>, hasMore: Boolean)

    //the next count playable items after current
    fun upcoming(count: Int, isPlayable: (Track) -> Boolean): List<QueueItem>

    fun save(): PersistedQueue
    fun restore(saved: PersistedQueue)
}
