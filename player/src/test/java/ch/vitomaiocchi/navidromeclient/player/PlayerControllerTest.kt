package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.TrackListItem
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Virtual time throughout, so three minute tracks cost nothing. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerControllerTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING)

    private fun TestScope.controller(library: FakeLibrary, engine: FakeAudioEngine) =
        PlayerController(library, backgroundScope, { engine })

    private fun tracks(n: Int) = (1..n).map { testTrack(it) }

    private fun ids(items: List<TrackListItem>): List<String> = items.map(::idOf)

    private fun idOf(item: TrackListItem): String = when (item) {
        is FakeItem -> item.track.id
        is TrackItem -> item.track.id
        else -> error("unexpected row: $item")
    }

    private suspend fun PlayerController.currentId() = currentTrack.first()?.id

    private suspend fun PlayerController.queued() = queue.first().activeQueue

    private suspend fun PlayerController.passive() = queue.first().passiveQueue

    @Test
    fun `play starts at the given index and reads only that row`() = runTest {
        val library = FakeLibrary(tracks(120))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 5)
        runCurrent()

        assertEquals("track6", player.currentId())
        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals(3.minutes, player.duration.first())
        // The row that plays is the only row read: the 114 behind it are not.
        assertEquals(1, library.fetchCount)
        assertEquals(114, player.passive().size)
    }

    @Test
    fun `the clock runs and the track ending rolls onto the next`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(1.seconds, player.position.first())

        engine.finishTrack()
        runCurrent()

        assertEquals("track2", player.currentId())
        assertEquals(Duration.ZERO, player.position.first())
        assertEquals(2, library.fetchCount)
    }

    @Test
    fun `running out of tracks ends in stopped with nothing current`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 4)
        runCurrent()
        assertEquals("track5", player.currentId())

        engine.finishTrack()
        runCurrent()

        assertEquals(PlayerState.STOPPED, player.state.first())
        assertNull(player.currentId())
        assertEquals(Duration.ZERO, player.duration.first())
    }

    @Test
    fun `pause freezes the clock and play resumes it`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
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
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        val duration = player.duration.first()

        player.seekTo(duration * 2)
        assertEquals(duration, player.position.first())

        player.seekTo(-5.seconds)
        assertEquals(Duration.ZERO, player.position.first())
    }

    @Test
    fun `queueAdd puts the track in the queued section, not at the end`() = runTest {
        val library = FakeLibrary(tracks(120))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        player.queueAdd(testTrack(50))

        assertEquals(listOf("track50"), ids(player.queued()))
        assertEquals(119, player.passive().size)
    }

    @Test
    fun `dragging a row across the queued boundary moves the boundary`() = runTest {
        val library = FakeLibrary(tracks(120))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        player.queueAdd(testTrack(50))
        player.queueAdd(testTrack(51))
        assertEquals(listOf("track50", "track51"), ids(player.queued()))

        // Index 0 is the first queued row; dropping it at index 3 leaves the queued section.
        player.queueMove(0, 3)
        assertEquals(listOf("track51"), ids(player.queued()))
        assertEquals(listOf("track2", "track3", "track50"), ids(player.passive()).take(3))

        // And back up again: it is queued once more.
        player.queueMove(3, 0)
        assertEquals(listOf("track50", "track51"), ids(player.queued()))
    }

    @Test
    fun `a queued row plays next and takes no autoplay row with it`() = runTest {
        val library = FakeLibrary(tracks(120))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        player.queueAdd(testTrack(50))

        engine.finishTrack()
        runCurrent()

        assertEquals("track50", player.currentId())
        assertTrue(ids(player.queued()).isEmpty())
        assertEquals("track2", ids(player.passive()).first())
    }

    @Test
    fun `previous walks back and re-pins so next replays the same track`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        player.next()
        runCurrent()
        assertEquals("track2", player.currentId())

        player.previous()
        runCurrent()

        assertEquals("track1", player.currentId())
        // The track that was playing is queued again, so it is not lost.
        assertEquals(listOf("track2"), ids(player.queued()))

        player.next()
        runCurrent()
        assertEquals("track2", player.currentId())
        assertTrue(ids(player.queued()).isEmpty())
        // Walking back replayed a row already read; nothing new was fetched.
        assertEquals(2, library.fetchCount)
    }

    @Test
    fun `previous on the first track starts it again`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 3)
        runCurrent()

        advanceTimeBy(5.seconds)
        runCurrent()
        assertEquals(5.seconds, player.position.first())

        player.previous()

        assertEquals("track4", player.currentId())
        assertEquals(Duration.ZERO, player.position.first())
    }

    @Test
    fun `a new tracklist keeps the queue the user built`() = runTest {
        val library = FakeLibrary(tracks(120))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        player.queueAdd(testTrack(50))

        player.play(list, 10)
        runCurrent()

        assertEquals("track11", player.currentId())
        assertEquals(listOf("track50"), ids(player.queued()))
    }

    @Test
    fun `a queue built with nothing playing starts from play`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.queueAdd(testTrack(7))

        assertNull(player.currentId())
        assertEquals(listOf("track7"), ids(player.queued()))
        assertEquals(PlayerState.STOPPED, player.state.first())

        player.play()
        runCurrent()

        assertEquals("track7", player.currentId())
        assertTrue(ids(player.queued()).isEmpty())
    }

    @Test
    fun `remove drops a queue row and never the current one`() = runTest {
        val library = FakeLibrary(tracks(120))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        player.queueAdd(testTrack(50))

        // Index 0 is the first queued row, not the current track.
        player.queueRemove(0)
        assertTrue(ids(player.queued()).isEmpty())
        assertEquals("track1", player.currentId())

        // The queue is now track2, track3, track4, ... so index 2 is track4.
        player.queueRemove(2)
        assertFalse(ids(player.passive()).contains("track4"))
    }

    @Test
    fun `a queue row keeps its identity from one read to the next`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        player.queueAdd(testTrack(50))

        assertSame(
            player.queue.first().activeQueue.single(),
            player.queue.first().activeQueue.single(),
        )
    }

    @Test
    fun `the engine is asked for the current track's stream url`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertEquals("stream/track1", engine.loaded.last().uri)
    }

    @Test
    fun `a play is scrobbled once, past half the track`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        advanceTimeBy(30.seconds)
        runCurrent()
        assertTrue(library.scrobbles.isEmpty())

        // Past the one minute threshold for a three minute track.
        advanceTimeBy(31.seconds)
        runCurrent()
        assertEquals(listOf("track1"), library.scrobbles)

        // And never twice for the same play.
        advanceTimeBy(60.seconds)
        runCurrent()
        assertEquals(listOf("track1"), library.scrobbles)
    }
}
