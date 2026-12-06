/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
PlayerStore implementation: writes the queue and playback state to disk in the background.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import android.content.Context
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.Persisted
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue

class FilePlayerStore(context: Context) : PlayerStore {
    override fun saveQueue(queue: PersistedQueue): Unit = TODO()
    override fun savePlayback(playback: PersistedPlayback): Unit = TODO()
    override suspend fun load(): Persisted = TODO()
}
