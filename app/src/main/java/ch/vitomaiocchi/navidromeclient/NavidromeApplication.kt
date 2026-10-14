package ch.vitomaiocchi.navidromeclient

import android.app.Application
import ch.vitomaiocchi.navidromeclient.player.PlayerSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Holds the composition root for the whole process, so the queue and its audio
 * outlive an activity restart instead of starting over. The scope is the
 * application's, because the queue outlives any one screen.
 *
 * It also starts [PlayerSessionService] on launch, so playback is hosted by the
 * service (not the screen) from the very beginning: backgrounding or closing the
 * app then leaves the music playing, and the service keeps the process alive.
 */
class NavidromeApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val backend: AppBackend by lazy { AppBackend(this, appScope) }

    override fun onCreate() {
        super.onCreate()
        // Compose the backend (which publishes the library to the playback host)
        // and start the service that hosts the player. Both are cheap and safe to
        // do on the main thread.
        backend
        PlayerSessionService.start(this)
    }
}
