package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "the network blipped and the player died" cases: a stream that drops for a
 * moment must be picked back up where it stopped, a stream that never comes back
 * must give up rather than spin, and a source the library cannot resolve must not
 * take the queue with it.
 *
 * Virtual time throughout, with a one second retry so the tests stay instant.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerResilienceTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")

    private fun tracks(n: Int) = (1..n).map { testTrack(it) }

    private fun TestScope.controller(
        library: FakeLibrary,
        engine: FakeAudioEngine,
        maxLoadRetries: Int = 3,
    ) = PlayerController(
        library,
        backgroundScope,
        { engine },
        maxLoadRetries = maxLoadRetries,
        retryDelay = { 1.seconds },
    )

    @Test
    fun `a dropped stream is reloaded and resumes where it stopped`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()
        advanceTimeBy(20.seconds)
        runCurrent()
        assertEquals(20.seconds, player.position.first())
        assertEquals(1, engine.loaded.size)

        // The connection dies mid-track.
        engine.fail()
        runCurrent()
        assertEquals(PlayerState.PAUSED, player.state.first())

        // A second later the same track is playing again, from where it stopped.
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(2, engine.loaded.size)
        assertEquals("stream/track1", engine.loaded.last().uri)
        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals(20.seconds, player.position.first())
    }

    @Test
    fun `a source that never comes back stops retrying instead of spinning`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        // Every load fails: the url is dead, not merely dropped.
        engine.failOnPlay = true
        val player = controller(library, engine, maxLoadRetries = 2)

        player.play(list, 0)
        runCurrent()
        runCurrent()

        advanceTimeBy(1.seconds)
        runCurrent()
        advanceTimeBy(1.seconds)
        runCurrent()
        // Long after the budget was spent, nothing is still looping.
        advanceTimeBy(60.seconds)
        runCurrent()

        // The first load plus exactly two retries, then it gave up and holds.
        assertEquals(3, engine.loaded.size)
        assertEquals(PlayerState.PAUSED, player.state.first())
    }

    @Test
    fun `pressing play after a failure reloads rather than staying stuck`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        // No automatic retry: this is only about the user's play recovering it.
        val player = controller(library, engine, maxLoadRetries = 0)

        player.play(list, 0)
        runCurrent()
        engine.fail()
        runCurrent()
        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals(1, engine.loaded.size)

        player.play()
        runCurrent()

        assertEquals(2, engine.loaded.size)
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `a paused track that fails is not retried behind the user's back`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()
        player.pause()
        runCurrent()
        engine.fail()
        runCurrent()

        advanceTimeBy(30.seconds)
        runCurrent()

        // One load, and the user's pause was respected: no reload loop.
        assertEquals(1, engine.loaded.size)
        assertEquals(PlayerState.PAUSED, player.state.first())
    }

    @Test
    fun `a file source is played from the file path`() = runTest {
        val library = FakeLibrary(tracks(5)) { AudioSource.File("/music/${it.id}.mp3") }
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertEquals("/music/track1.mp3", engine.loaded.last().uri)
        assertTrue(engine.loaded.last().headers.isEmpty())
    }

    @Test
    fun `a network source carries its headers to the engine`() = runTest {
        val library = FakeLibrary(tracks(5)) {
            AudioSource.Network("stream/${it.id}", mapOf("Authorization" to "Bearer token"))
        }
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertEquals(
            mapOf("Authorization" to "Bearer token"),
            engine.loaded.last().headers,
        )
    }

    @Test
    fun `a source the library cannot resolve holds without tearing the queue down`() = runTest {
        val library = FakeLibrary(tracks(5)) { AudioSource.Failed }
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        // Nothing was loadable, so it holds on the track - but the queue survives,
        // so the user can move on.
        assertTrue(engine.loaded.isEmpty())
        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals("track1", player.currentTrack.first()?.id)
        assertEquals(Duration.ZERO, player.position.first())
    }
}
