package ch.vitomaiocchi.navidromeclient

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Holds the composition root for the whole process, so the queue and its audio
 * outlive an activity restart instead of starting over. The scope is the
 * application's, because the queue outlives any one screen.
 */
class NavidromeApplication : Application() {
    val backend: AppBackend by lazy {
        AppBackend(this, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
    }
}
