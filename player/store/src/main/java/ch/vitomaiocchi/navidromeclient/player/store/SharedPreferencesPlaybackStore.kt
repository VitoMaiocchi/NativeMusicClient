/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Android persistence implementation: the encoded playback snapshot in one preferences file and the moving play position in a second one, so a position tick never rewrites the queue.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.StoredPlayback
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class SharedPreferencesPlaybackStore(context: Context) : PlaybackStore {

    private val appContext = context.applicationContext

    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private val positions = appContext.getSharedPreferences(POSITION_PREFERENCES, Context.MODE_PRIVATE)

    private val lock = Any()

    private var lastQueue: String? = null

    private var lastTrackList: TrackList? = null

    private var lastPlayWhenReady: Boolean? = null

    private var lastPosition: Long = Long.MIN_VALUE

    override fun load(): StoredPlayback? {
        val text = try {
            preferences.getString(KEY, null)
        } catch (e: Exception) {
            null
        } ?: return null
        val stored = try {
            PlaybackCodec.decode(text)
        } catch (e: Exception) {
            null
        } ?: return null
        val position = try {
            positions.getLong(POSITION_KEY, NO_POSITION)
        } catch (e: Exception) {
            NO_POSITION
        }
        val playWhenReady = try {
            positions.getBoolean(READY_KEY, stored.playWhenReady)
        } catch (e: Exception) {
            stored.playWhenReady
        }
        synchronized(lock) {
            lastQueue = stored.queue
            lastTrackList = stored.trackList
            lastPosition = position.takeIf { it != NO_POSITION } ?: lastPosition
            lastPlayWhenReady = playWhenReady
        }
        val restoredPosition = if (position == NO_POSITION) stored.position else position.coerceAtLeast(0).milliseconds
        return stored.copy(position = restoredPosition, playWhenReady = playWhenReady)
    }

    override fun saveQueue(queue: String, trackList: TrackList) {
        try {
            synchronized(lock) {
                if (queue == lastQueue && trackList == lastTrackList) return
                val snapshot = PlaybackCodec.encode(
                    StoredPlayback(queue, trackList, Duration.ZERO, false),
                )
                lastQueue = queue
                lastTrackList = trackList
                preferences.edit().putString(KEY, snapshot).apply()
            }
        } catch (e: Exception) {
            Unit
        }
    }

    override fun saveState(position: Duration, playWhenReady: Boolean) {
        val millis = position.inWholeMilliseconds.coerceAtLeast(0)
        try {
            synchronized(lock) {
                if (millis == lastPosition && playWhenReady == lastPlayWhenReady) return
                lastPosition = millis
                lastPlayWhenReady = playWhenReady
                positions.edit()
                    .putLong(POSITION_KEY, millis)
                    .putBoolean(READY_KEY, playWhenReady)
                    .apply()
            }
        } catch (e: Exception) {
            Unit
        }
    }

    private companion object {
        const val PREFERENCES = "player_state"

        const val KEY = "state"

        const val POSITION_PREFERENCES = "player_position"

        const val POSITION_KEY = "position"

        const val READY_KEY = "playWhenReady"

        const val NO_POSITION = Long.MIN_VALUE
    }
}
