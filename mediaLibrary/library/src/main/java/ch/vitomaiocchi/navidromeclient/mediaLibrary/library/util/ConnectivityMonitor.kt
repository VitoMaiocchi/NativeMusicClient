/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Polls the remote library and publishes whether it is reachable, so the rest of the library can react to connectivity changes.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.produce
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withTimeoutOrNull

internal class ConnectivityMonitor(
    private val remote: RemoteLibrary,
    private val interval: Duration = 10.seconds,
    private val changes: Flow<Unit>? = null,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val offline: Flow<Boolean> = channelFlow {
        val signals: ReceiveChannel<Unit>? = changes?.let { source ->
            this.produce(capacity = Channel.CONFLATED) { source.collect { send(Unit) } }
        }
        while (true) {
            send(!reachable())
            if (signals == null) {
                delay(interval)
            } else {
                val change = withTimeoutOrNull(interval) { signals.receiveCatching() }
                if (change != null && change.isClosed) delay(interval)
            }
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

fun networkChanges(context: Context): Flow<Unit> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        private var validated: Boolean? = null

        override fun onAvailable(network: Network) {
            trySend(Unit)
        }

        override fun onLost(network: Network) {
            validated = null
            trySend(Unit)
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val current = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (current != validated) {
                validated = current
                trySend(Unit)
            }
        }
    }
    val registered = try {
        manager?.registerDefaultNetworkCallback(callback)
        manager != null
    } catch (e: Exception) {
        false
    }
    if (!registered) trySend(Unit)
    awaitClose { if (registered) manager?.unregisterNetworkCallback(callback) }
}
