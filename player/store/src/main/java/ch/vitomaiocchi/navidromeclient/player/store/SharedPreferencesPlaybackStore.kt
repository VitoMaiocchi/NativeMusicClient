/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Android persistence implementation: one encoded playback snapshot in SharedPreferences.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import android.content.Context
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.StoredPlayback

class SharedPreferencesPlaybackStore(context: Context) : PlaybackStore {

    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    override fun load(): StoredPlayback? {
        val text = try {
            preferences.getString(KEY, null)
        } catch (e: Exception) {
            null
        } ?: return null
        return try {
            PlaybackCodec.decode(text)
        } catch (e: Exception) {
            null
        }
    }

    override fun save(playback: StoredPlayback) {
        try {
            preferences.edit().putString(KEY, PlaybackCodec.encode(playback)).apply()
        } catch (e: Exception) {
            Unit
        }
    }

    private companion object {
        const val PREFERENCES = "player_state"
        const val KEY = "state"
    }
}
