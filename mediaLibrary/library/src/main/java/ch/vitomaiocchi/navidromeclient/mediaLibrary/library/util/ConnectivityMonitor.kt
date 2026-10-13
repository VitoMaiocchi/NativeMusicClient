package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Watches whether the remote library is reachable by pinging it on a timer.
 *
 * The flow is false while a ping answers and true as soon as one does not, so a
 * change in connectivity surfaces on its own - a subscriber sees it flip without
 * having asked for a read. It is cold: pings happen only while it is collected.
 */
internal class ConnectivityMonitor(
    private val remote: RemoteLibrary,
    private val interval: Duration = 10.seconds,
) {
    val offline: Flow<Boolean> = flow {
        while (true) {
            emit(!reachable())
            delay(interval)
        }
    }

    private suspend fun reachable(): Boolean = try {
        remote.ping()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
