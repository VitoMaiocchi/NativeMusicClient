/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Pure PlayerQueue implementation: active queue, frozen passive window and a small history.
*/

package ch.vitomaiocchi.navidromeclient.player.queue

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.QueueItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue

class WindowPlayerQueue : PlayerQueue {
    override val queue: Queue get() = TODO()

    override fun play(context: TrackList, startIndex: Int, start: Track, upcoming: List<Track>, hasMore: Boolean): Unit = TODO()
    override fun add(track: Track): Unit = TODO()
    override fun move(uid: Long, active: Boolean, after: Long?): Unit = TODO()
    override fun remove(uid: Long): Unit = TODO()
    override fun skipTo(uid: Long): Boolean = TODO()
    override fun advance(isPlayable: (Track) -> Boolean): Boolean = TODO()
    override fun previous(): Boolean = TODO()

    override val contextNext: Int get() = TODO()
    override val contextAnchor: String? get() = TODO()
    override fun appendContext(tracks: List<Track>, hasMore: Boolean): Unit = TODO()

    override fun upcoming(count: Int, isPlayable: (Track) -> Boolean): List<QueueItem> = TODO()

    override fun save(): PersistedQueue = TODO()
    override fun restore(saved: PersistedQueue): Unit = TODO()
}
