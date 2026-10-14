package ch.vitomaiocchi.navidromeclient.ui

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.screens.QueueMove
import ch.vitomaiocchi.navidromeclient.ui.screens.QueueRow
import ch.vitomaiocchi.navidromeclient.ui.screens.QueueRows
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rows the queue draws, the arithmetic a drop goes through and the reads the
 * list costs. The first two have to match what the player does with the same
 * numbers, or the list and the queue it came from disagree the moment a row is
 * dragged. The third is why the rows are kept as entries and not as tracks: a
 * queue is put together without reading a row, so a long autoplay tail costs
 * nothing until it is on screen.
 */
class QueueRowsTest {

    /** A queue entry that counts how often it was asked for its track. */
    private class FakeEntry(val track: Track) : ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry<Track> {
        var fetches = 0

        // Nothing in hand until the row is read: a peek before that is null, and
        // after it the row is cached, so a repeat resolve never reads it again.
        override fun peek(): Track? = if (fetches > 0) track else null

        override fun observe(): Flow<Track?> {
            fetches++
            return flowOf(track)
        }
    }

    private val current = FakeEntry(track("t1"))
    private val queued = listOf(FakeEntry(track("t2")), FakeEntry(track("t3")))
    private val autoplay = listOf(FakeEntry(track("t4")), FakeEntry(track("t5")))

    private fun track(id: String) =
        Track(id, id, "Artist", "cover$id", "artist$id", "album$id", 0, Duration.ZERO, false)

    private fun queue(current: FakeEntry?, queued: List<FakeEntry>, autoplay: List<FakeEntry>) = Queue(
        trackList = TrackList.Empty,
        current = current?.track,
        activeQueue = TestLazyList(queued),
        passiveQueue = TestLazyList(autoplay),
    )

    private fun queued() = queue(current, queued, autoplay)

    /** The track ids of the rows, in the order they are drawn. */
    private fun ids(rows: QueueRows): List<String> =
        rows.rows.map { it.track?.id ?: (it.entry as FakeEntry).track.id }

    private fun ids(rows: List<QueueRow>): List<String> =
        rows.map { it.track?.id ?: (it.entry as FakeEntry).track.id }

    @Test
    fun `rows run from the current track through autoplay`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertEquals(listOf("t1", "t2", "t3", "t4", "t5"), ids(rows))
        assertEquals(0, rows.currentIndex)
        assertEquals(listOf("t2", "t3"), ids(rows.activeRows))
        assertEquals(listOf("t4", "t5"), ids(rows.autoplayRows))
        assertEquals(listOf("t1"), ids(rows.playingRows))
        assertEquals(2, rows.activeSize)
        assertTrue(rows.rows.first().current)
    }

    @Test
    fun `a drop past the split moves a row out of the queued section`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        val move = rows.move(rows.rows[1].key, rows.rows[4].key)

        // Indices count from the first queued row, which is what the player is told.
        assertEquals(QueueMove(0, 3), move)
        assertEquals(listOf("t1", "t3", "t4", "t5", "t2"), ids(rows))
        // The row took the queued section's boundary with it.
        assertEquals(1, rows.activeSize)
        assertEquals(listOf("t3"), ids(rows.activeRows))
        assertEquals(listOf("t4", "t5", "t2"), ids(rows.autoplayRows))
    }

    @Test
    fun `a row carried across the split is drawn on the far side the moment it gets there`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())
        rows.beginDrag(rows.rows[1].entry!!)

        // Mid-drag move; the drag callback names the row it is over, not the one it
        // carries. The carried row has to be drawn among the autoplay rows now, or
        // the drop lands somewhere other than where the finger is.
        assertEquals(QueueMove(0, 2), rows.move(rows.rows[1].key, rows.rows[3].key))
        assertEquals(1, rows.activeSize)
        assertEquals(listOf("t3"), ids(rows.activeRows))
        assertEquals(listOf("t4", "t2", "t5"), ids(rows.autoplayRows))

        // It was let go there: it stays there, with nothing about it recomputed.
        rows.dropped()
        assertEquals(listOf("t3"), ids(rows.activeRows))
        assertEquals(listOf("t4", "t2", "t5"), ids(rows.autoplayRows))
    }

    @Test
    fun `the playing row is still drawn while a row is carried over it`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())
        rows.beginDrag(rows.rows[4].entry!!)

        assertEquals(QueueMove(3, 0), rows.move(rows.rows[4].key, rows.rows[0].key))

        // The carried row is above the playing track in the list now. The track that
        // is playing is still drawn, under its own heading: it is the one row that
        // nothing - not even a row pulled past it - can take off the screen.
        assertEquals(listOf("t1"), ids(rows.playingRows))
        assertTrue(rows.rows.any { it.current })
    }

    @Test
    fun `a drop back over the split adds the row to the queued section`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertEquals(QueueMove(2, 0), rows.move(rows.rows[3].key, rows.rows[1].key))
        assertEquals(3, rows.activeSize)
    }

    @Test
    fun `a drop inside one section leaves the split alone`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertEquals(QueueMove(2, 3), rows.move(rows.rows[3].key, rows.rows[4].key))
        assertEquals(2, rows.activeSize)
    }

    @Test
    fun `with nothing playing the queue starts at its first row`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queue(null, queued, autoplay))

        assertEquals(-1, rows.currentIndex)
        assertTrue(rows.rows.none { it.current })
        assertEquals(QueueMove(0, 2), rows.move(rows.rows[0].key, rows.rows[2].key))
    }

    @Test
    fun `a drop on the playing track puts the row at the head of the queue`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        // The row is drawn over the playing track, which nothing else below can be
        // told about: the head of the queue is the first index the player has.
        assertEquals(QueueMove(3, 0), rows.move(rows.rows[4].key, rows.rows[0].key))
        assertEquals(listOf("t5", "t1", "t2", "t3", "t4"), ids(rows))
        assertEquals(1, rows.currentIndex)
        // Now one of the queued rows, so the split moved with it.
        assertEquals(3, rows.activeSize)
        assertEquals(listOf("t5", "t2", "t3"), ids(rows.activeRows))
    }

    @Test
    fun `a row dragged over the playing track and back down keeps its place`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertEquals(QueueMove(3, 0), rows.move(rows.rows[4].key, rows.rows[0].key))
        // Back down onto the row it started above: from the head of the queue to
        // just past it, which is where it already is.
        assertEquals(QueueMove(0, 1), rows.move(rows.rows[0].key, rows.rows[2].key))
        assertEquals(listOf("t1", "t2", "t5", "t3", "t4"), ids(rows))
    }

    @Test
    fun `a row that is not in the list is not moved`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertNull(rows.move("nowhere", rows.rows[1].key))
        assertNull(rows.move(rows.rows[1].key, rows.rows[1].key))
    }

    @Test
    fun `the same track twice in the queue is two rows`() = runBlocking {
        val rows = QueueRows()
        val twice = track("t4")
        val first = FakeEntry(twice)
        val second = FakeEntry(twice)
        rows.sync(queue(current, emptyList(), listOf(first, second)))

        // Two entries, so two rows with keys of their own: a key that repeated here
        // would be two rows the list cannot tell apart.
        assertEquals(listOf("t1", "t4", "t4"), ids(rows))
        assertNotEquals(rows.rows[1].key, rows.rows[2].key)
    }

    @Test
    fun `a row keeps its key when the queue is emitted again`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())
        val keys = rows.rows.map { it.key }

        rows.sync(queued())

        // The same row, so the list rebuilds nothing and the row is not re-read.
        assertEquals(keys, rows.rows.map { it.key })
    }

    @Test
    fun `putting the queue together reads no rows`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        // The whole point: a sync is bookkeeping, not a scan of the tracklist.
        assertEquals(0, current.fetches)
        assertEquals(0, queued.sumOf { it.fetches })
        assertEquals(0, autoplay.sumOf { it.fetches })
    }

    @Test
    fun `only the rows that are asked about are read`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        // What a screenful costs: the two queued rows under the playing one, and
        // nothing else - the autoplay tail behind them is never touched.
        rows.resolve(rows.rows[1].entry!!)
        rows.resolve(rows.rows[2].entry!!)

        assertEquals(0, current.fetches)
        assertEquals(1, queued[0].fetches)
        assertEquals(1, queued[1].fetches)
        assertEquals(0, autoplay.sumOf { it.fetches })
    }

    @Test
    fun `a row is read once however often it is resolved`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())
        val entry = rows.rows[1].entry!!

        assertSame(queued[0].track, rows.resolve(entry))
        assertSame(queued[0].track, rows.resolve(entry))

        assertEquals(1, queued[0].fetches)
    }

    @Test
    fun `an empty queue is no rows`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())
        rows.sync(null)

        assertTrue(rows.rows.isEmpty())
        assertEquals(0, rows.activeSize)
        assertEquals(-1, rows.currentIndex)
    }
}
