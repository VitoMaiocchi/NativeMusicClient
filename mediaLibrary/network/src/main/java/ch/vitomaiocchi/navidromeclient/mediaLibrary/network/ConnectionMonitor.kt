/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Combines Android connectivity with server reachability pings into the connection StateFlow.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection

internal class ConnectionMonitor(
    context: Context,
    private val probe: suspend () -> Unit,
) {
    private val connectivity =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val attempt = AtomicInteger(0)

    @Volatile
    private var networkAvailable: Boolean = hasNetwork(connectivity.activeNetwork)

    private val _state = MutableStateFlow(
        if (networkAvailable) Connection.ONLINE else Connection.OFFLINE,
    )

    val state: StateFlow<Connection> = _state

    init {
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                networkAvailable = true
                wake.trySend(Unit)
            }

            override fun onLost(network: Network) {
                networkAvailable = hasNetwork(connectivity.activeNetwork)
                if (!networkAvailable) _state.value = Connection.OFFLINE
                wake.trySend(Unit)
            }

            override fun onUnavailable() {
                networkAvailable = false
                _state.value = Connection.OFFLINE
                wake.trySend(Unit)
            }
        })
        scope.launch { loop() }
    }

    fun reportSuccess() {
        _state.value = Connection.ONLINE
    }

    fun reportFailure() {
        _state.value = if (networkAvailable) Connection.SERVER_UNREACHABLE else Connection.OFFLINE
        wake.trySend(Unit)
    }

    private suspend fun loop() {
        while (true) {
            if (!networkAvailable) {
                _state.value = Connection.OFFLINE
                attempt.set(0)
                wake.receive()
                continue
            }
            try {
                probe()
                _state.value = Connection.ONLINE
                attempt.set(0)
                wake.receive()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = if (networkAvailable) Connection.SERVER_UNREACHABLE else Connection.OFFLINE
                val wait = BACKOFF_MS[attempt.getAndIncrement().coerceAtMost(BACKOFF_MS.lastIndex)]
                withTimeoutOrNull(wait) { wake.receive() }
                if (!networkAvailable) attempt.set(0)
            }
        }
    }

    private fun hasNetwork(network: Network?): Boolean {
        if (network == null) return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private companion object {
        val BACKOFF_MS = longArrayOf(2_000, 5_000, 10_000, 30_000, 60_000)
    }
}
