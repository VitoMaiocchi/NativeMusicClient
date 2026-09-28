package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The queue arithmetic on its own, with no engine or clock in the way. */
class QueueCoreTest {

    private val a = FakeItem(testTrack(1)) {}
    private val b = FakeItem(testTrack(2)) {}
    private val c = FakeItem(testTrack(3)) {}
    private val d = FakeItem(testTrack(4)) {}

    private fun ids(items: List<TrackListItem>): List<String> = items.map { idOf(it) }

    private fun idOf(item: TrackListItem): String = (item as FakeItem).track.id

    @Test
    fun `start begins at the index and keeps the queued rows`() {
        val core = QueueCore()

        core.start(listOf(a, b, c), index = 2, kept = listOf(d))

        val queue = core.snapshot()
        assertEquals("track3", idOf(queue.current!!))
        assertEquals(listOf("track4"), ids(queue.activeQueue))
        assertTrue(queue.passiveQueue.isEmpty())
    }

    @Test
    fun `advance consumes a queued row, then the autoplay rows`() {
        val core = QueueCore()
        core.start(listOf(a, b, c), index = 0, kept = listOf(d))

        assertEquals("track4", idOf(core.advance()!!))
        assertTrue(core.snapshot().activeQueue.isEmpty())
        assertEquals("track2", idOf(core.advance()!!))
    }

    @Test
    fun `move and remove ignore indices outside the queue`() {
        val core = QueueCore()
        core.start(listOf(a, b, c, d), index = 0, kept = emptyList())

        core.move(0, 99)
        core.move(-1, 0)
        core.remove(5)
        core.remove(-1)

        assertEquals(listOf("track2", "track3", "track4"), ids(core.snapshot().passiveQueue))
    }

    @Test
    fun `a queue built with nothing playing starts from its first row`() {
        val core = QueueCore()
        core.add(a)
        core.add(b)

        val waiting = core.snapshot()
        assertNull(waiting.current)
        assertEquals(listOf("track2", "track1"), ids(waiting.activeQueue))

        assertEquals("track2", idOf(core.playHead()!!))
        assertEquals(listOf("track1"), ids(core.snapshot().activeQueue))
    }

    @Test
    fun `clear leaves an empty queue with no tracklist`() {
        val core = QueueCore()
        core.start(listOf(a, b), index = 0, kept = emptyList())
        core.setTrackList(TrackList.Empty)

        core.clear()

        val queue = core.snapshot()
        assertNull(queue.current)
        assertTrue(queue.activeQueue.isEmpty())
        assertTrue(queue.passiveQueue.isEmpty())
        assertTrue(core.isEmpty)
    }
}
