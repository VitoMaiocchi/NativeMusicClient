package ch.vitomaiocchi.navidromeclient.mediaLibrary
import android.content.Context
import java.security.SecureRandom

/**
 * Per-install Subsonic salt. Generated once and reused for every request, as
 * required by the salted-token auth scheme.
 */
internal class SaltStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("media_library", Context.MODE_PRIVATE)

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
