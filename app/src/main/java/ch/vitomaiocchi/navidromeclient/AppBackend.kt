package ch.vitomaiocchi.navidromeclient

import android.content.Context
import ch.vitomaiocchi.navidromeclient.dummy.DummyImageSource
import ch.vitomaiocchi.navidromeclient.dummy.DummyMediaLibrary
import ch.vitomaiocchi.navidromeclient.dummy.DummyPlayer
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import ch.vitomaiocchi.navidromeclient.mediaLibrary.MediaRepository
import kotlinx.coroutines.CoroutineScope

/**
 * The composition root, built once per process and handed to :ui. :app is the
 * only module that may see every implementation, so this is the one place they
 * are constructed and wired to each other.
 *
 * [mediaLibrary] is the real [MediaRepository] as soon as a server is
 * configured - see the credentials :app bakes in from `credentials.env`. On a
 * fresh checkout there are none, so the fake library stands in and the app still
 * runs. [imageSource] and [player] are still fake: those modules have no
 * implementation yet, so the real library is fed to fakes that do not care where
 * their data comes from.
 */
class AppBackend(
    context: Context,
    scope: CoroutineScope,
    credentials: BackendCredentials = buildCredentials(),
) {
    val mediaLibrary: MediaLibrary =
        if (credentials.isConfigured) MediaRepository(context, credentials) else DummyMediaLibrary()

    val imageSource: ImageSource = DummyImageSource()

    val player: Player = DummyPlayer(mediaLibrary, scope)
}

/** Credentials read from [BuildConfig], which `app/build.gradle.kts` fills from `credentials.env`. */
internal fun buildCredentials(): BackendCredentials = BackendCredentials(
    baseUrl = BuildConfig.SUBSONIC_URL,
    username = BuildConfig.SUBSONIC_USER,
    password = BuildConfig.SUBSONIC_PASSWORD,
)

/** A server needs at least an address and a user; a passwordless server is allowed. */
internal val BackendCredentials.isConfigured: Boolean
    get() = baseUrl.isNotBlank() && username.isNotBlank()
