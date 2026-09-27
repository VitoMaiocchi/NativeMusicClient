package ch.vitomaiocchi.navidromeclient.ui

import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rows the queue draws and the arithmetic a drop goes through: which index
 * the player is told about, and where the split between queued and autoplay rows
 * ends up. Both have to match what the player does with the same numbers, or the
 * list and the queue it came from disagree the moment a row is dragged.
 */
class QueueRowsTest {

    /** A queue entry that counts how often it was asked for its track. */
    private class Entry(val track: Track) : TrackListItem {
        var fetches = 0
        override suspend fun fetch(): Flow<Track?> {
            fetches++
            return flowOf(track)
        }
    }

    private val current = Entry(track("t1"))
    private val queued = listOf(Entry(track("t2")), Entry(track("t3")))
    private val autoplay = listOf(Entry(track("t4")), Entry(track("t5")))

    private fun track(id: String) =
        Track(id, id, "Artist", "cover$id", "artist$id", "album$id", 0, Duration.ZERO)

    private fun queue(current: Entry?, queued: List<Entry>, autoplay: List<Entry>) = Queue(
        current = current,
        activeQueue = queued,
        passiveQueue = autoplay,
        trackList = TrackList.Empty,
    )

    private fun queued() = queue(current, queued, autoplay)

    @Test
    fun `rows run from the current track through autoplay`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertEquals(listOf("t1#1", "t2#1", "t3#1", "t4#1", "t5#1"), rows.rows.map { it.key })
        assertEquals(1, rows.lead)
        assertEquals(2, rows.activeSize)
        assertTrue(rows.rows.first().current)
    }

    @Test
    fun `a drop past the split moves a row out of the queued section`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        val move = rows.move("t2#1", "t5#1")

        // Indices count from the first queued row, which is what the player is told.
        assertEquals(QueueMove(0, 3), move)
        assertEquals(listOf("t1#1", "t3#1", "t4#1", "t5#1", "t2#1"), rows.rows.map { it.key })
        // The row took the queued section's boundary with it.
        assertEquals(1, rows.activeSize)
    }

    @Test
    fun `a drop back over the split adds the row to the queued section`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertEquals(QueueMove(2, 0), rows.move("t4#1", "t2#1"))
        assertEquals(3, rows.activeSize)
    }

    @Test
    fun `a drop inside one section leaves the split alone`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertEquals(QueueMove(2, 3), rows.move("t4#1", "t5#1"))
        assertEquals(2, rows.activeSize)
    }

    @Test
    fun `with nothing playing the queue starts at its first row`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queue(null, queued, autoplay))

        assertEquals(0, rows.lead)
        assertTrue(rows.rows.none { it.current })
        assertEquals(QueueMove(0, 2), rows.move("t2#1", "t4#1"))
    }

    @Test
    fun `a row that is not in the list is not moved`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())

        assertNull(rows.move("nowhere", "t2#1"))
        assertNull(rows.move("t2#1", "t2#1"))
    }

    @Test
    fun `the same track twice in the queue is two rows`() = runBlocking {
        val rows = QueueRows()
        val twice = track("t4")
        rows.sync(queue(current, emptyList(), listOf(Entry(twice), Entry(twice))))

        assertEquals(listOf("t1#1", "t4#1", "t4#2"), rows.rows.map { it.key })
    }

    @Test
    fun `a queue entry is fetched once however often it is read`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())
        rows.sync(queued())

        assertEquals(1, current.fetches)
        assertEquals(1, queued.first().fetches)
        assertEquals(1, autoplay.first().fetches)
    }

    @Test
    fun `an empty queue is no rows`() = runBlocking {
        val rows = QueueRows()
        rows.sync(queued())
        rows.sync(null)

        assertTrue(rows.rows.isEmpty())
        assertEquals(0, rows.activeSize)
        assertEquals(0, rows.lead)
    }
}
