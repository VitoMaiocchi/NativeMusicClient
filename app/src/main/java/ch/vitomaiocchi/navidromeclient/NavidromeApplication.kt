package ch.vitomaiocchi.navidromeclient

import android.app.Application
import ch.vitomaiocchi.navidromeclient.dummy.DummyBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The composition root: the fake backend is built once for the whole process, so
 * the queue and its audio outlive an activity restart instead of starting over.
 * :app is the only module that may see every implementation.
 */
class NavidromeApplication : Application() {
    val backend: DummyBackend by lazy {
        DummyBackend(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
    }
}
