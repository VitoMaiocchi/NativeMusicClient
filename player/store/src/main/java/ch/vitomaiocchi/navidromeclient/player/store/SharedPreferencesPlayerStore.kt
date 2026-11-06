/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Android store: the encoded queue in one preferences file and the small playback snapshot in a second one, so a position tick never rewrites the queue.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import android.content.Context
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SharedPreferencesPlayerStore(context: Context) : PlayerStore {

    private val application = context.applicationContext

    private val queuePreferences =
        application.getSharedPreferences(QUEUE_PREFERENCES, Context.MODE_PRIVATE)

    private val playbackPreferences =
        application.getSharedPreferences(PLAYBACK_PREFERENCES, Context.MODE_PRIVATE)

    private val lock = Any()

    private var lastQueue: PersistedQueue? = null

    private var lastPlayback: PersistedPlayback? = null

    override suspend fun saveQueue(queue: PersistedQueue) = withContext(Dispatchers.IO) {
        try {
            val snapshot = synchronized(lock) {
                if (queue == lastQueue && queuePreferences.contains(QUEUE_KEY)) return@synchronized null
                lastQueue = queue
                QueueCodec.encode(queue)
            } ?: return@withContext
            queuePreferences.edit().putString(QUEUE_KEY, snapshot).apply()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Unit
        }
    }

    override suspend fun loadQueue(): PersistedQueue? = withContext(Dispatchers.IO) {
        try {
            val text = queuePreferences.getString(QUEUE_KEY, null) ?: return@withContext null
            val queue = QueueCodec.decode(text) ?: return@withContext null
            synchronized(lock) { lastQueue = queue }
            queue
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun savePlayback(playback: PersistedPlayback) = withContext(Dispatchers.IO) {
        try {
            val snapshot = synchronized(lock) {
                if (playback == lastPlayback) return@synchronized null
                lastPlayback = playback
                playback
            } ?: return@withContext
            playbackPreferences.edit()
                .putLong(POSITION_KEY, snapshot.position.inWholeMilliseconds.coerceAtLeast(0))
                .putBoolean(PLAYING_KEY, snapshot.wasPlaying)
                .apply()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Unit
        }
    }

    override suspend fun loadPlayback(): PersistedPlayback? = withContext(Dispatchers.IO) {
        try {
            if (!playbackPreferences.contains(POSITION_KEY)) return@withContext null
            val playback = PersistedPlayback(
                position = playbackPreferences.getLong(POSITION_KEY, 0).coerceAtLeast(0).milliseconds,
                wasPlaying = playbackPreferences.getBoolean(PLAYING_KEY, false),
            )
            synchronized(lock) { lastPlayback = playback }
            playback
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private companion object {
        const val QUEUE_PREFERENCES = "player_queue"

        const val QUEUE_KEY = "queue"

        const val PLAYBACK_PREFERENCES = "player_playback"

        const val POSITION_KEY = "position"

        const val PLAYING_KEY = "wasPlaying"
    }
}
