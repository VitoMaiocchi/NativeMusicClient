package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.types.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Virtual time, so a three minute track takes no time at all. */
class DummyPlayerTest {

    private val library = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING)

    private fun TestScope.player() = DummyPlayer(DummyMediaLibrary(), backgroundScope)

    private suspend fun DummyPlayer.currentId() = currentTrack.first()?.id

    private suspend fun DummyPlayer.queuedIds() =
        queue.first().activeQueue.map { it.fetch().first()?.id }

    private suspend fun DummyPlayer.autoplayIds() =
        queue.first().passiveQueue.map { it.fetch().first()?.id }

    @Test
    fun `play starts at the index it is given`() = runTest {
        val player = player()
        player.play(library, 5)
        runCurrent()

        assertEquals("track6", player.currentId())
        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals(DummyData.tracks[5].duration, player.duration.first())
    }

    @Test
    fun `the clock runs and rolls onto the next track at the end`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()
        val first = player.duration.first()

        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(1.seconds, player.position.first())

        // Wind on to exactly where the first track ends.
        advanceTimeBy(first - 1.seconds)
        runCurrent()
        assertEquals("track2", player.currentId())
        assertEquals(Duration.ZERO, player.position.first())
    }

    @Test
    fun `playing the last track ends in stopped with nothing current`() = runTest {
        val player = player()
        player.play(library, DummyData.tracks.lastIndex)
        runCurrent()
        assertEquals("track120", player.currentId())

        advanceTimeBy(player.duration.first() + 1.seconds)
        runCurrent()

        assertEquals(PlayerState.STOPPED, player.state.first())
        assertNull(player.currentId())
        assertEquals(Duration.ZERO, player.duration.first())
    }

    @Test
    fun `pause freezes the clock and play resumes it`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()

        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(2.seconds, player.position.first())

        player.pause()
        assertEquals(PlayerState.PAUSED, player.state.first())
        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals(2.seconds, player.position.first())

        player.play()
        assertEquals(PlayerState.PLAYING, player.state.first())
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(3.seconds, player.position.first())
    }

    @Test
    fun `seek stops at the ends of the track`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()
        val duration = player.duration.first()

        player.seekTo(duration * 2)
        assertEquals(duration, player.position.first())

        player.seekTo(-5.seconds)
        assertEquals(Duration.ZERO, player.position.first())
    }

    @Test
    fun `queueAdd puts the track in the queued section, not at the end`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()

        player.queueAdd(DummyData.tracks[50])

        assertEquals(listOf("track51"), player.queuedIds())
        assertEquals(119, player.autoplayIds().size)
    }

    @Test
    fun `dragging a row across the queued boundary moves the boundary`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()
        player.queueAdd(DummyData.tracks[50])
        player.queueAdd(DummyData.tracks[51])
        assertEquals(listOf("track51", "track52"), player.queuedIds())

        // Index 0 is the first queued row; dropping it at index 3 leaves the queued section.
        player.queueMove(0, 3)
        assertEquals(listOf("track52"), player.queuedIds())
        assertEquals(listOf("track2", "track3", "track51"), player.autoplayIds().take(3))

        // And back up again: it is queued once more.
        player.queueMove(3, 0)
        assertEquals(listOf("track51", "track52"), player.queuedIds())
    }

    @Test
    fun `a queued row plays next and takes no autoplay row with it`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()
        player.queueAdd(DummyData.tracks[50])

        advanceTimeBy(player.duration.first() + 1.seconds)
        runCurrent()

        // The queued row is the one that plays, and the queued section is empty
        // again: the row behind it is autoplay, not something the user asked for.
        assertEquals("track51", player.currentId())
        assertTrue(player.queuedIds().isEmpty())
        assertEquals("track2", player.autoplayIds().first())
    }

    @Test
    fun `skipping keeps the rest of the queued section queued`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()
        player.queueAdd(DummyData.tracks[50])
        player.queueAdd(DummyData.tracks[51])
        assertEquals(listOf("track51", "track52"), player.queuedIds())

        advanceTimeBy(player.duration.first() + 1.seconds)
        runCurrent()

        assertEquals("track51", player.currentId())
        assertEquals(listOf("track52"), player.queuedIds())
    }

    @Test
    fun `a queue row keeps its identity from one read to the next`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()
        player.queueAdd(DummyData.tracks[50])

        // The ui tells rows apart by identity. Handing out a fresh item per read
        // would look to it like the whole queue changing at once.
        assertSame(
            player.queue.first().activeQueue.single(),
            player.queue.first().activeQueue.single(),
        )
    }

    @Test
    fun `remove drops a queue row and never the current one`() = runTest {
        val player = player()
        player.play(library, 0)
        runCurrent()
        player.queueAdd(DummyData.tracks[50])

        // Index 0 is the first queued row, not the current track.
        player.queueRemove(0)
        assertTrue(player.queuedIds().isEmpty())
        assertEquals("track1", player.currentId())

        // The queue is now track2, track3, track4, ... so index 2 is track4.
        player.queueRemove(2)
        assertFalse(player.autoplayIds().contains("track4"))
    }

    @Test
    fun `the backend hands out a player that can play`() = runTest {
        val backend = DummyBackend(backgroundScope)

        backend.player.play(library, 2)
        runCurrent()

        assertEquals("track3", backend.player.currentTrack.first()?.id)
        assertEquals(120, backend.mediaLibrary.getTracks(library).first().size)
    }
}
