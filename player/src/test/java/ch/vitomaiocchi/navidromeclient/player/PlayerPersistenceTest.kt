/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests queue, position and state persistence across player restarts and the storage codec.
*/

package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerPersistenceTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")

    private fun TestScope.controller(
        library: FakeLibrary,
        engine: FakeAudioEngine,
        store: PlayerStore,
    ) = PlayerController(
        library,
        backgroundScope,
        { engine },
        maxLoadRetries = 0,
        retryDelay = { Duration.ZERO },
        store = store,
    )

    private fun tracks(n: Int) = (1..n).map { testTrack(it) }

    @Test
    fun `the queue and current track survive a restart`() = runTest {
        val library = FakeLibrary(tracks(10))
        val store = InMemoryPlayerStore()

        val firstEngine = FakeAudioEngine { testScheduler.currentTime }
        val first = controller(library, firstEngine, store)
        first.play(list, 0)
        runCurrent()
        first.queueAdd(testTrack(50))
        first.seekTo(30.seconds)
        runCurrent()
        first.release()
        runCurrent()

        val secondEngine = FakeAudioEngine { testScheduler.currentTime }
        val second = controller(library, secondEngine, store)
        runCurrent()

        assertEquals("track1", second.currentTrack.first()?.id)
        assertEquals(30.seconds, second.position.first())
        assertEquals(PlayerState.PLAYING, second.state.first())
        assertEquals(9, second.queue.first().passiveQueue.size)
        assertEquals("track2", second.queue.first().passiveQueue[0].observe().first()?.id)
        assertEquals(1, second.queue.first().activeQueue.size)
        assertEquals("track50", second.queue.first().activeQueue[0].peek()?.id)
        assertEquals("stream/track1", secondEngine.loaded.single().uri)
    }

    @Test
    fun `a paused track survives a restart and plays from the saved position`() = runTest {
        val library = FakeLibrary(tracks(5))
        val store = InMemoryPlayerStore()

        val firstEngine = FakeAudioEngine { testScheduler.currentTime }
        val first = controller(library, firstEngine, store)
        first.play(list, 0)
        runCurrent()
        advanceTimeBy(5.seconds)
        runCurrent()
        first.pause()
        runCurrent()
        first.release()
        runCurrent()

        val secondEngine = FakeAudioEngine { testScheduler.currentTime }
        val second = controller(library, secondEngine, store)
        runCurrent()

        assertEquals("track1", second.currentTrack.first()?.id)
        assertEquals(5.seconds, second.position.first())
        assertEquals(PlayerState.PAUSED, second.state.first())
        assertTrue(secondEngine.loaded.isEmpty())
        assertEquals(4, second.queue.first().passiveQueue.size)

        second.play()
        runCurrent()

        assertEquals("stream/track1", secondEngine.loaded.single().uri)
        assertEquals(5.seconds, second.position.first())
        assertEquals(PlayerState.PLAYING, second.state.first())
    }

    @Test
    fun `the queue is restored even when its track list can no longer be resolved`() = runTest {
        val tracks = tracks(8)
        val library = FakeLibrary(emptyList())
        val store = InMemoryPlayerStore()
        store.saved = StoredPlayer(
            trackList = list,
            queue = StoredQueue(
                segments = listOf(StoredSegment.Run(2, 3)),
                activeSize = 0,
                current = tracks[6],
                history = emptyList(),
            ),
            positionMs = 1_234,
            playWhenReady = false,
            state = PlayerState.PAUSED,
        )

        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine, store)
        runCurrent()

        assertEquals("track7", player.currentTrack.first()?.id)
        assertEquals(1_234.milliseconds, player.position.first())
        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals(0, player.queue.first().passiveQueue.size)
        assertTrue(engine.loaded.isEmpty())
    }

    @Test
    fun `the codec round trips queue segments history and playback state`() {
        val tracks = tracks(8)
        val stored = StoredPlayer(
            trackList = TrackList.Library(SortType.TOP_RATED, SortOrder.ASCENDING, "a|b\nc"),
            queue = StoredQueue(
                segments = listOf(
                    StoredSegment.Run(2, 3),
                    StoredSegment.Item(tracks[5].copy(title = "A|B\nC %")),
                ),
                activeSize = 1,
                current = tracks[0],
                history = listOf(tracks[7]),
            ),
            positionMs = 5_000,
            playWhenReady = true,
            state = PlayerState.PLAYING,
        )

        val decoded = PlayerStateCodec.decode(PlayerStateCodec.encode(stored))

        assertEquals(stored, decoded)
    }

    @Test
    fun `malformed stored state is rejected`() {
        assertNull(PlayerStateCodec.decode(""))
        assertNull(PlayerStateCodec.decode("garbage"))
        assertNull(PlayerStateCodec.decode("1|Q|0|0|0|false|PAUSED"))
    }
}
