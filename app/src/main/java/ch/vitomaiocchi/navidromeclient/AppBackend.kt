package ch.vitomaiocchi.navidromeclient

import android.content.Context
import ch.vitomaiocchi.navidromeclient.imageSource.CoilImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import ch.vitomaiocchi.navidromeclient.mediaLibrary.MediaRepository
import ch.vitomaiocchi.navidromeclient.player.PlayerController
import kotlinx.coroutines.CoroutineScope

/**
 * The composition root, built once per process and handed to :ui. :app is the
 * only module that may see every implementation, so this is the one place they
 * are constructed and wired to each other.
 *
 * [mediaLibrary] is the real [MediaRepository], built from the credentials :app
 * bakes in from `credentials.env`.
 *
 * [imageSource] is the real [CoilImageSource] over that library, because the
 * source fetches the urls the library hands it.
 *
 * [player] is the real [PlayerController] over that same library, resolving
 * stream urls through it. The queue is real.
 */
class AppBackend(
    context: Context,
    scope: CoroutineScope,
    credentials: BackendCredentials = buildCredentials(),
) {
    val mediaLibrary: MediaLibrary = MediaRepository(context, credentials)

    val imageSource: ImageSource = CoilImageSource(context, mediaLibrary)

    val player: Player = PlayerController(context, mediaLibrary, scope)
}

/** Credentials read from [BuildConfig], which `app/build.gradle.kts` fills from `credentials.env`. */
internal fun buildCredentials(): BackendCredentials = BackendCredentials(
    baseUrl = BuildConfig.SUBSONIC_URL,
    username = BuildConfig.SUBSONIC_USER,
    password = BuildConfig.SUBSONIC_PASSWORD,
)
