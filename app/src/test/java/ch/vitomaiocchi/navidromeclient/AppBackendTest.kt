package ch.vitomaiocchi.navidromeclient

import android.content.Context
import ch.vitomaiocchi.navidromeclient.imageSource.CoilImageSource
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import ch.vitomaiocchi.navidromeclient.mediaLibrary.MediaRepository
import ch.vitomaiocchi.navidromeclient.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The composition root wires the real implementations. Everything it builds is
 * constructed without touching the network - [MediaRepository] talks to nothing
 * until it is read from, and [CoilImageSource] only sets up its caches - so a
 * backend is safe to construct here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppBackendTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob())

    private fun backend(url: String, user: String): AppBackend = AppBackend(
        context = context,
        scope = scope,
        credentials = BackendCredentials(url, user, "secret"),
    )

    @Test
    fun `a configured server selects the real media library`() {
        assertTrue(backend("https://nd.example", "listener").mediaLibrary is MediaRepository)
    }

    @Test
    fun `a configured server wires the real image source over the real library`() {
        val backend = backend("https://nd.example", "listener")

        assertTrue(backend.mediaLibrary is MediaRepository)
        assertTrue(backend.imageSource is CoilImageSource)
    }

    @Test
    fun `a configured server wires the real player over the real library`() {
        val backend = backend("https://nd.example", "listener")

        assertTrue(backend.mediaLibrary is MediaRepository)
        assertTrue(backend.player is PlayerController)
    }
}
