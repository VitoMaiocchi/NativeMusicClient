/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However, all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient

import android.content.Context
import ch.vitomaiocchi.navidromeclient.dummyBackend.DummyMediaLibrary
import ch.vitomaiocchi.navidromeclient.dummyBackend.DummyPlayer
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
    dummyLibrary: Boolean = BuildConfig.DUMMY_LIBRARY,
    dummyPlayer: Boolean = BuildConfig.DUMMY_PLAYER,
) {
    private val fakeLibrary: DummyMediaLibrary? = if (dummyLibrary) DummyMediaLibrary(context.cacheDir) else null

    val mediaLibrary: MediaLibrary = fakeLibrary ?: MediaRepository(context, credentials)

    private val fakePlayer: DummyPlayer? = if (dummyPlayer) DummyPlayer(mediaLibrary, context = context) else null

    init {
        if (fakePlayer == null) PlaybackHost.install(context, mediaLibrary, scope)
    }

    val player: Player
        get() = fakePlayer ?: PlaybackHost.playerOrCreate()
            ?: error("the player was requested before AppBackend installed the host")
}

internal fun buildCredentials(): BackendCredentials = BackendCredentials(
    baseUrl = BuildConfig.SUBSONIC_URL,
    username = BuildConfig.SUBSONIC_USER,
    password = BuildConfig.SUBSONIC_PASSWORD,
)
