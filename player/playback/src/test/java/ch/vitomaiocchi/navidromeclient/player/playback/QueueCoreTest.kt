/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests the queue arithmetic in isolation: start, advance, move and remove.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueCoreTest {

    private fun entry(index: Int): Entry<Track> = object : Entry<Track> {
        override fun peek(): Track = testTrack(index)
        override fun observe(): Flow<Track?> = flowOf(testTrack(index))
    }

    private fun listOfTracks(vararg indices: Int): LazyList<Track> =
        FakeLazyList(indices.map { entry(it) })

    private suspend fun Entry<Track>.id(): String = observe().first()!!.id

    private suspend fun ids(items: LazyList<Track>): List<String> =
        (0 until items.size).map { items[it].id() }

    @Test
    fun `start begins at the index and keeps the queued rows`() = runBlocking {
        val core = QueueCore()
        core.add(testTrack(4))

        val first = core.start(listOfTracks(1, 2, 3), index = 2)!!
        core.setCurrent(testTrack(3))

        assertEquals("track3", first.id())
        val queue = core.snapshot()
        assertEquals("track3", queue.current!!.id)
        assertEquals(listOf("track4"), ids(queue.activeQueue))
        assertTrue(queue.passiveQueue.size == 0)
    }

    @Test
    fun `advance consumes a queued row, then the autoplay rows`() = runBlocking {
        val core = QueueCore()
        core.add(testTrack(4))
        core.start(listOfTracks(1, 2, 3), index = 0)
        core.setCurrent(testTrack(1))

        assertEquals("track4", core.advance()!!.id())
        assertTrue(core.snapshot().activeQueue.size == 0)
        assertEquals("track2", core.advance()!!.id())
    }

    @Test
    fun `the history of played tracks stays bounded`() = runBlocking {
        val core = QueueCore()
        core.start(FakeLazyList((0..499).map { entry(it) }), index = 0)
        repeat(300) {
            core.setCurrent(testTrack(it))
            core.advance()
        }

        assertEquals(200, core.export().history.size)
        assertEquals("track299", core.export().history.last().id)
    }

    @Test
    fun `a restored history longer than the limit is truncated`() = runBlocking {
        val core = QueueCore()
        val stored = StoredQueue(
            segments = listOf(StoredSegment.Run(0, 3)),
            activeSize = 0,
            current = testTrack(0),
            history = (1..300).map { testTrack(it) },
        )

        assertTrue(core.restore(stored, FakeLazyList((0..2).map { entry(it) })))
        assertEquals(200, core.export().history.size)
        assertEquals("track300", core.export().history.last().id)
    }

    @Test
    fun `move and remove ignore indices outside the queue`() = runBlocking {
        val core = QueueCore()
        core.start(listOfTracks(1, 2, 3, 4), index = 0)
        core.setCurrent(testTrack(1))

        core.move(0, 99)
        core.move(-1, 0)
        core.remove(5)
        core.remove(-1)

        assertEquals(listOf("track2", "track3", "track4"), ids(core.snapshot().passiveQueue))
    }

    @Test
    fun `a move across the queued boundary moves the boundary with it`() = runBlocking {
        val core = QueueCore()
        core.start(listOfTracks(1, 2, 3), index = 0)
        core.setCurrent(testTrack(1))
        core.add(testTrack(9))

        assertEquals(listOf("track9"), ids(core.snapshot().activeQueue))

        core.move(0, 2)

        assertTrue(core.snapshot().activeQueue.size == 0)
        assertEquals(listOf("track2", "track3", "track9"), ids(core.snapshot().passiveQueue).take(3))
    }

    @Test
    fun `a queue built with nothing playing plays in the order it was queued`() = runBlocking {
        val core = QueueCore()
        core.add(testTrack(1))
        core.add(testTrack(2))

        val waiting = core.snapshot()
        assertNull(waiting.current)
        assertEquals(listOf("track1", "track2"), ids(waiting.activeQueue))

        assertEquals("track1", core.playHead()!!.id())
        assertEquals(listOf("track2"), ids(core.snapshot().activeQueue))
    }

    @Test
    fun `back walks history and re-pins the track being left`() = runBlocking {
        val core = QueueCore()
        core.start(listOfTracks(1, 2, 3), index = 0)
        core.setCurrent(testTrack(1))
        core.advance()
        core.setCurrent(testTrack(2))

        val back = core.back()

        assertEquals("track1", (back as Back.Move).track.id)
        assertEquals("track1", core.snapshot().current!!.id)
        assertEquals(listOf("track2"), ids(core.snapshot().activeQueue))
    }

    @Test
    fun `a slice of the queued rows resolves the rows it claims`() = runBlocking {
        val core = QueueCore()
        core.start(FakeLazyList((0..19).map { entry(it) }), index = 0)
        core.setCurrent(testTrack(0))
        core.add(testTrack(99))
        val queued = core.snapshot().activeQueue
        assertEquals(listOf("track99"), ids(queued))
        val passive = core.snapshot().passiveQueue
        assertEquals(19, passive.size)
        assertEquals(listOf("track15", "track16"), ids(passive.slice(14, 2)))
        assertEquals(listOf("track1", "track2"), ids(passive.slice(0, 2)))
    }
    @Test
    fun `clear leaves an empty queue with no tracklist`() = runBlocking {
        val core = QueueCore()
        core.start(listOfTracks(1, 2), index = 0)
        core.setCurrent(testTrack(1))
        core.setTrackList(TrackList.Empty)

        core.clear()

        val queue = core.snapshot()
        assertNull(queue.current)
        assertTrue(queue.activeQueue.size == 0)
        assertTrue(queue.passiveQueue.size == 0)
        assertTrue(core.isEmpty)
        assertFalse(core.hasCurrent)
    }
}
