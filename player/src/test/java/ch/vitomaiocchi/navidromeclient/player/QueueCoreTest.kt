package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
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

/** The queue arithmetic on its own, with no engine or clock in the way. */
class QueueCoreTest {

    private fun entry(index: Int): Entry<Track> = object : Entry<Track> {
        override fun peek(): Track = testTrack(index)
        override fun observe(): Flow<Track?> = flowOf(testTrack(index))
    }

    /** A tracklist that names its rows by index, so a row can be checked by id. */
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

        // The row that plays is handed back to be resolved; it is not in the queue.
        assertEquals("track3", first.id())
        val queue = core.snapshot()
        assertEquals("track3", queue.current!!.id)
        // The row the user queued before is still queued, after the new current.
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

        // Index 0 is the queued row; dropping it later in the queue unqueues it.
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
        // The second swipe goes after the first, not in front of it.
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
        // The track that was playing is queued again, so next replays it.
        assertEquals(listOf("track2"), ids(core.snapshot().activeQueue))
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
