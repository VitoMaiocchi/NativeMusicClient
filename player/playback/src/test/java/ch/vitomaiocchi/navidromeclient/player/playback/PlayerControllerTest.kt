/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests queue playback, advancing, seeking and state under virtual time.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackControllerTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")

    private fun TestScope.controller(library: FakeLibrary, engine: FakeAudioEngine): PlaybackController {
        val player = PlaybackController(
            library,
            engine,
            PlaybackStore.None,
            backgroundScope,
            resolveDispatcher = StandardTestDispatcher(testScheduler),
        )
        backgroundScope.launch { player.position.collect { } }
        return player
    }

    private fun tracks(n: Int) = (1..n).map { testTrack(it) }

    private suspend fun ids(items: LazyList<Track>): List<String> =
        (0 until items.size).map { items[it].observe().first()!!.id }

    private suspend fun PlaybackController.currentId() = currentTrack.first()?.id

    private suspend fun PlaybackController.queued() = queue.first().activeQueue

    private suspend fun PlaybackController.passive() = queue.first().passiveQueue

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
    fun `a broken cover art flow does not stop playback`() = runTest {
        val library = FakeLibrary(tracks(3), coverArtFailure = true)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        engine.finishTrack()
        runCurrent()

        assertEquals("track2", player.currentId())
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `running out of tracks pauses on the last track and keeps the queue`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 4)
        runCurrent()
        assertEquals("track5", player.currentId())

        engine.finishTrack()
        runCurrent()

        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals("track5", player.currentId())
        assertEquals(Duration.ZERO, player.position.first())
        assertEquals("track5", player.queue.first().current?.id)
        assertEquals(list, player.queue.first().trackList)
        assertFalse(engine.stopped)
    }

    @Test
    fun `the last track can be played again after the queue ran out`() = runTest {
        val library = FakeLibrary(tracks(2))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 1)
        runCurrent()

        engine.finishTrack()
        runCurrent()
        assertEquals(PlayerState.PAUSED, player.state.first())

        player.play()
        runCurrent()

        assertEquals("track2", player.currentId())
        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals("track2", engine.loaded.last().mediaId)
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
    fun `a track ending while paused does not start the next one`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        player.pause()
        runCurrent()
        engine.finishTrack()
        runCurrent()

        assertEquals("track1", player.currentId())
        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals(1, engine.loaded.size)
    }

    @Test
    fun `a buffer event while paused keeps the player paused`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        player.pause()
        runCurrent()
        engine.buffering()
        runCurrent()
        assertEquals(PlayerState.PAUSED, player.state.first())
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

        player.queueMove(0, 3)
        assertEquals(listOf("track51"), ids(player.queued()))
        assertEquals(listOf("track2", "track3", "track50"), ids(player.passive()).take(3))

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
        assertEquals(listOf("track2"), ids(player.queued()))

        player.next()
        runCurrent()
        assertEquals("track2", player.currentId())
        assertTrue(ids(player.queued()).isEmpty())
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

        player.queueRemove(0)
        assertTrue(ids(player.queued()).isEmpty())
        assertEquals("track1", player.currentId())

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
            player.queue.first().activeQueue[0],
            player.queue.first().activeQueue[0],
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

        advanceTimeBy(89.seconds)
        runCurrent()
        assertTrue(library.scrobbles.isEmpty())

        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(listOf("track1"), library.scrobbles)

        advanceTimeBy(120.seconds)
        runCurrent()
        assertEquals(listOf("track1"), library.scrobbles)
    }

    @Test
    fun `seeking past the halfway point does not scrobble`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        player.seekTo(89.seconds)
        advanceTimeBy(5.seconds)
        runCurrent()

        assertTrue(library.scrobbles.isEmpty())
    }

    @Test
    fun `skipping while paused loads the next track without starting audio`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        player.pause()

        player.next()
        runCurrent()

        assertEquals("track2", player.currentId())
        assertEquals(PlayerState.PAUSED, player.state.first())
    }

    @Test
    fun `short tracks are never scrobbled`() = runTest {
        val library = FakeLibrary(listOf(testTrack(1, duration = 20.seconds)))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        advanceTimeBy(25.seconds)
        runCurrent()

        assertTrue(library.scrobbles.isEmpty())
    }

    @Test
    fun `tracks just over the minimum are scrobbled after half their duration`() = runTest {
        val library = FakeLibrary(listOf(testTrack(1, duration = 40.seconds)))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        advanceTimeBy(19.seconds)
        runCurrent()
        assertTrue(library.scrobbles.isEmpty())

        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(listOf("track1"), library.scrobbles)
    }

    @Test
    fun `long tracks are scrobbled after four minutes`() = runTest {
        val library = FakeLibrary(listOf(testTrack(1, duration = 20.minutes)))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        advanceTimeBy(239.seconds)
        runCurrent()
        assertTrue(library.scrobbles.isEmpty())

        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(listOf("track1"), library.scrobbles)
    }
}
