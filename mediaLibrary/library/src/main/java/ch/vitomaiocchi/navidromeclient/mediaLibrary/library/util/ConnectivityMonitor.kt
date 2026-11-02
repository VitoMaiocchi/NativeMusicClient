/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Polls the remote library and publishes whether it is reachable, so the rest of the library can react to connectivity changes.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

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
