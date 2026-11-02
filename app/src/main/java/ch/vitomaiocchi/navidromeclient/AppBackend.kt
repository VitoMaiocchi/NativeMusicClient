/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import ch.vitomaiocchi.navidromeclient.mediaLibrary.MediaRepository
import ch.vitomaiocchi.navidromeclient.player.PlaybackHost
import kotlinx.coroutines.CoroutineScope

class AppBackend(
    context: Context,
    scope: CoroutineScope,
    credentials: BackendCredentials = buildCredentials(),
) {
    val mediaLibrary: MediaLibrary = MediaRepository(context, credentials)

    init {
        PlaybackHost.install(context, mediaLibrary, scope)
    }

    val player: Player
        get() = PlaybackHost.playerOrCreate()
            ?: error("the player was requested before AppBackend installed the host")
}

internal fun buildCredentials(): BackendCredentials = BackendCredentials(
    baseUrl = BuildConfig.SUBSONIC_URL,
    username = BuildConfig.SUBSONIC_USER,
    password = BuildConfig.SUBSONIC_PASSWORD,
)
