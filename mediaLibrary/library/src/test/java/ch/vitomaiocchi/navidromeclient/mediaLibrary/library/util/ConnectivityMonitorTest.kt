/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that the connectivity monitor reports online while the remote answers and offline as soon as it fails.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.FakeRemoteLibrary
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectivityMonitorTest {

    @Test
    fun `stays online while pings answer`() = runTest {
        val remote = FakeRemoteLibrary()
        val offline = ConnectivityMonitor(remote, 10.seconds).offline.take(2).toList()
        assertEquals(listOf(false, false), offline)
    }

    @Test
    fun `goes offline when a ping fails`() = runTest {
        val remote = FakeRemoteLibrary().apply { online = false }
        val offline = ConnectivityMonitor(remote, 10.seconds).offline.take(2).toList()
        assertEquals(listOf(true, true), offline)
    }

    @Test
    fun `follows the server live, both ways`() = runTest {
        val remote = FakeRemoteLibrary()
        val monitor = ConnectivityMonitor(remote, 10.seconds)
        val seen = mutableListOf<Boolean>()
        val job = launch { monitor.offline.collect { seen += it } }

        runCurrent()
        assertEquals(listOf(false), seen)

        remote.online = false
        advanceTimeBy(11.seconds)
        runCurrent()
        assertEquals(listOf(false, true), seen)

        remote.online = true
        advanceTimeBy(11.seconds)
        runCurrent()
        assertEquals(listOf(false, true, false), seen)

        job.cancel()
    }

    @Test
    fun `a connectivity change re-pings without waiting for the interval`() = runTest {
        val remote = FakeRemoteLibrary()
        val changes = MutableSharedFlow<Unit>()
        val monitor = ConnectivityMonitor(remote, 10.seconds, changes)
        val seen = mutableListOf<Boolean>()
        val job = launch { monitor.offline.collect { seen += it } }

        runCurrent()
        assertEquals(listOf(false), seen)

        remote.online = false
        changes.emit(Unit)
        runCurrent()
        assertEquals(listOf(false, true), seen)

        job.cancel()
    }
}
