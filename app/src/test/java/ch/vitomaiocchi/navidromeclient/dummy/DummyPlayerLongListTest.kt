package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A tracklist of thousands must start from the tapped row without reading the
 * whole list: a row's page is a network round trip, so resolving all of them up
 * front makes tapping a track in a big list take seconds. [CountingItem] records
 * every row that is actually resolved, and [fetch] has the same shape as a real
 * one - the cached miss first, the track once its page has been read.
 */
class DummyPlayerLongListTest {

    private val library = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING)

    private class CountingItem(
        private val track: Track,
        private val reads: AtomicInteger,
    ) : TrackListItem {
        override suspend fun fetch(): Flow<Track?> = flow {
            emit(null)
            reads.incrementAndGet()
            emit(track)
        }
    }

    /** Delegates everything to the dummy library but makes the tracklist huge. */
    private class CountingLibrary(
        private val delegate: MediaLibrary,
        private val size: Int,
    ) : MediaLibrary by delegate {
        val reads = AtomicInteger()

        override fun getTracks(trackList: TrackList): Flow<List<TrackListItem>> =
            flowOf((0 until size).map { CountingItem(track(it), reads) })

        private fun track(i: Int) =
            DummyData.tracks[i % DummyData.tracks.size].copy(id = "track$i", title = "Track $i")
    }

    private fun TestScope.player(library: MediaLibrary) = DummyPlayer(library, backgroundScope)

    @Test
    fun `starting a long tracklist reads only the tapped row`() = runTest {
        val backend = CountingLibrary(DummyMediaLibrary(), size = 5_000)
        val player = player(backend)

        player.play(library, 0)
        runCurrent()

        assertEquals("track0", player.currentTrack.first()?.id)
        // One row to start, not five thousand: the rest of the queue stays lazy.
        assertEquals(1, backend.reads.get())
        assertEquals(4_999, player.queue.first().passiveQueue.size)
    }

    @Test
    fun `the next track reads one more row, still not the whole list`() = runTest {
        val backend = CountingLibrary(DummyMediaLibrary(), size = 5_000)
        val player = player(backend)

        player.play(library, 0)
        runCurrent()
        player.next()
        runCurrent()

        assertEquals("track1", player.currentTrack.first()?.id)
        assertEquals(2, backend.reads.get())
        assertTrue(backend.reads.get() < 5_000)
    }
}
