/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Behaviour tests for the slice queue: playback start, advance and history, offline skipping, edits and persistence.
*/

package ch.vitomaiocchi.navidromeclient.player.queue

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuePlayerTest {

    private val list = TrackList.Album("album")

    private fun library(vararg tracks: Track): FakeLibrary =
        FakeLibrary().apply { put(list, tracks.toList()) }

    private fun TestScope.player(library: FakeLibrary, store: FakeStore = FakeStore()): QueuePlayer =
        QueuePlayer(library, store, this, UnconfinedTestDispatcher(testScheduler))

    @Test
    fun `play starts at the requested index`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2"))
        val queue = player(library)
        queue.play(list, 1)
        advanceUntilIdle()

        val snapshot = queue.queue.value
        assertEquals("t1", snapshot.current?.id)
        assertEquals(emptyList<String>(), snapshot.activeQueue.ids())
        assertEquals(listOf("t2"), snapshot.passiveQueue.ids())
    }

    @Test
    fun `next advances and records history`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2"))
        val queue = player(library)
        queue.play(list, 0)
        advanceUntilIdle()

        queue.next()
        advanceUntilIdle()

        assertEquals("t1", queue.queue.value.current?.id)
        assertEquals(listOf("t2"), queue.queue.value.passiveQueue.ids())
        assertEquals(emptyList<String>(), queue.queue.value.activeQueue.ids())

        queue.previous()
        advanceUntilIdle()
        assertEquals("t0", queue.queue.value.current?.id)
    }

    @Test
    fun `previous moves the current track back to the head of the queue`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2"))
        val queue = player(library)
        queue.play(list, 0)
        advanceUntilIdle()
        queue.next()
        advanceUntilIdle()

        queue.previous()
        advanceUntilIdle()

        val snapshot = queue.queue.value
        assertEquals("t0", snapshot.current?.id)
        assertEquals(listOf("t1"), snapshot.activeQueue.ids())
        assertEquals(listOf("t2"), snapshot.passiveQueue.ids())
    }

    @Test
    fun `previous is refused offline when the previous track is online only`() = runTest {
        val library = library(track("t0"), track("t1"))
        val queue = player(library)
        queue.play(list, 0)
        advanceUntilIdle()
        queue.next()
        advanceUntilIdle()

        queue.previous(offline = true)
        advanceUntilIdle()

        assertEquals("t1", queue.queue.value.current?.id)
    }

    @Test
    fun `next offline skips unavailable tracks without removing them`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2", offline = true), track("t3"))
        val queue = player(library)
        queue.play(list, 0)
        advanceUntilIdle()

        queue.next(offline = true)
        advanceUntilIdle()
        assertEquals("t2", queue.queue.value.current?.id)
        assertEquals(listOf("t1", "t3"), queue.queue.value.passiveQueue.ids())

        queue.next(offline = false)
        advanceUntilIdle()
        assertEquals("t1", queue.queue.value.current?.id)
    }

    @Test
    fun `play offline starts at the first available track`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2", offline = true))
        val queue = player(library)

        queue.play(list, 0, offline = true)
        advanceUntilIdle()

        assertEquals("t2", queue.queue.value.current?.id)
        assertEquals(listOf("t0", "t1"), queue.queue.value.passiveQueue.ids())
    }

    @Test
    fun `add and move respect the active and passive split`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2"))
        val queue = player(library)
        queue.play(list, 0)
        advanceUntilIdle()

        queue.add(track("queued"))
        advanceUntilIdle()
        assertEquals(listOf("queued"), queue.queue.value.activeQueue.ids())

        queue.move(0, 2)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), queue.queue.value.activeQueue.ids())
        assertEquals(listOf("t1", "t2", "queued"), queue.queue.value.passiveQueue.ids())
    }

    @Test
    fun `remove drops the item at the index`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2"))
        val queue = player(library)
        queue.play(list, 0)
        advanceUntilIdle()

        queue.remove(0)
        advanceUntilIdle()

        assertEquals("t0", queue.queue.value.current?.id)
        assertEquals(listOf("t2"), queue.queue.value.passiveQueue.ids())
    }

    @Test
    fun `persists ranges instead of materialising them`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2"), track("t3"))
        val store = FakeStore()
        val queue = player(library, store)

        queue.play(list, 0)
        advanceUntilIdle()

        val persisted = store.queue ?: error("queue was not persisted")
        assertEquals(list, persisted.trackList)
        assertEquals("t0", persisted.current?.id)
        assertTrue(persisted.activeQueue.isEmpty())
        assertEquals(listOf(QueueSlice.TrackListSlice(1, 4)), persisted.passiveQueue)
    }

    @Test
    fun `restores a persisted queue`() = runTest {
        val library = library(track("t0"), track("t1"), track("t2"), track("t3"))
        val store = FakeStore().apply {
            queue = PersistedQueue(
                trackList = list,
                current = track("t2"),
                history = emptyList(),
                activeQueue = emptyList(),
                passiveQueue = listOf(QueueSlice.TrackListSlice(3, 4)),
            )
        }
        val queue = player(library, store)
        advanceUntilIdle()

        val snapshot = queue.queue.value
        assertEquals("t2", snapshot.current?.id)
        assertEquals(listOf("t3"), snapshot.passiveQueue.ids())
        assertEquals(emptyList<String>(), snapshot.activeQueue.ids())
    }

    @Test
    fun `an empty queue exposes nothing`() = runTest {
        val queue = player(library())
        advanceUntilIdle()

        assertNull(queue.queue.value.current)
        assertEquals(0, queue.queue.value.activeQueue.size)
        assertEquals(0, queue.queue.value.passiveQueue.size)
    }
}
