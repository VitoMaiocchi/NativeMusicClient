package ch.vitomaiocchi.navidromeclient

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import ch.vitomaiocchi.navidromeclient.mediaLibrary.MediaRepository
import ch.vitomaiocchi.navidromeclient.player.PlaybackHost
import kotlinx.coroutines.CoroutineScope

/**
 * The composition root, built once per process and handed to :ui. :app is the
 * only module that may see every implementation, so this is the one place they
 * are constructed and wired to each other.
 *
 * [mediaLibrary] is the real [MediaRepository], built from the credentials :app
 * bakes in from `credentials.env`. It also owns the media sources (covers from
 * Coil, stream urls), so the ui draws and the player streams through it.
 *
 * [player] is the real [PlayerController] over that same library. It is not built
 * here any more: it is published to [PlaybackHost] along with the library, and
 * built on first use - by [NavidromeApplication] starting
 * `PlayerSessionService`, or by the ui if it asks first. That way the service
 * hosts playback for the whole process and it outlives the screen.
 */
class AppBackend(
    context: Context,
    scope: CoroutineScope,
    credentials: BackendCredentials = buildCredentials(),
) {
    val mediaLibrary: MediaLibrary = MediaRepository(context, credentials)

    init {
        // Publish the library and the scope the player is built from, so the
        // hosting service can build it without knowing how :app composes it.
        PlaybackHost.install(context, mediaLibrary, scope)
    }

    /**
     * The player, hosted by `PlayerSessionService` and shared for the process.
     * Built on first access, so the ui and the service drive one queue.
     */
    val player: Player
        get() = PlaybackHost.playerOrCreate()
            ?: error("the player was requested before AppBackend installed the host")
}

/** Credentials read from [BuildConfig], which `app/build.gradle.kts` fills from `credentials.env`. */
internal fun buildCredentials(): BackendCredentials = BackendCredentials(
    baseUrl = BuildConfig.SUBSONIC_URL,
    username = BuildConfig.SUBSONIC_USER,
    password = BuildConfig.SUBSONIC_PASSWORD,
)
