/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary
import android.content.Context
import java.security.SecureRandom

internal class SaltStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("media_library", Context.MODE_PRIVATE)

    @Synchronized
    fun get(): String {
        prefs.getString(KEY, null)?.let { return it }
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val salt = bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY, salt).apply()
        return salt
    }

    private companion object {
        const val KEY = "subsonic_salt"
    }
}
