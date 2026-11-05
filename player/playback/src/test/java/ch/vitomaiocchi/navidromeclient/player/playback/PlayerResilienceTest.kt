/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests retry and recovery when a stream drops or a source cannot be loaded.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerResilienceTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")

    private fun tracks(n: Int) = (1..n).map { testTrack(it) }

    private fun TestScope.controller(
        library: FakeLibrary,
        engine: FakeAudioEngine,
        maxLoadRetries: Int = 3,
    ): PlaybackController {
        val player = PlaybackController(
            library,
            engine,
            PlaybackStore.None,
            backgroundScope,
            maxLoadRetries = maxLoadRetries,
            retryDelay = { 1.seconds },
            resolveDispatcher = StandardTestDispatcher(testScheduler),
        )
        backgroundScope.launch { player.position.collect { } }
        return player
    }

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

        engine.fail()
        runCurrent()
        assertEquals(PlayerState.PAUSED, player.state.first())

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
        engine.failOnPlay = true
        val player = controller(library, engine, maxLoadRetries = 2)

        player.play(list, 0)
        runCurrent()
        runCurrent()

        advanceTimeBy(1.seconds)
        runCurrent()
        advanceTimeBy(1.seconds)
        runCurrent()
        advanceTimeBy(60.seconds)
        runCurrent()

        assertEquals(3, engine.loaded.size)
        assertEquals(PlayerState.PAUSED, player.state.first())
    }

    @Test
    fun `pressing play after a failure reloads rather than staying stuck`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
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

        assertEquals(1, engine.loaded.size)
        assertEquals(PlayerState.PAUSED, player.state.first())
    }

    @Test
    fun `losing audio focus pauses and play resumes where it stopped`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        advanceTimeBy(15.seconds)
        runCurrent()

        engine.interrupt()
        runCurrent()

        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals(15.seconds, player.position.first())

        player.play()
        runCurrent()

        assertEquals(1, engine.loaded.size)
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `regaining audio focus resumes playback without a reload`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()
        advanceTimeBy(10.seconds)
        runCurrent()

        engine.interrupt()
        runCurrent()
        assertEquals(PlayerState.PAUSED, player.state.first())

        engine.resume()
        runCurrent()

        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals(1, engine.loaded.size)
        assertEquals(10.seconds, player.position.first())
    }

    @Test
    fun `a transient resolve failure is retried until the track advances`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        library.failNextResolve(1)
        engine.finishTrack()
        runCurrent()
        assertEquals(PlayerState.PAUSED, player.state.first())

        advanceTimeBy(1.seconds)
        runCurrent()

        assertEquals("track2", player.currentTrack.first()?.id)
        assertEquals("track2", engine.loaded.last().mediaId)
    }

    @Test
    fun `a failing player task does not take playback down`() = runTest {
        val library = FakeLibrary(
            tracks(2),
            offlineFlow = flow { throw AssertionError("offline monitor crashed") },
        )
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertEquals("track1", player.currentTrack.first()?.id)
        assertEquals(PlayerState.PLAYING, player.state.first())

        engine.finishTrack()
        runCurrent()

        assertEquals("track2", player.currentTrack.first()?.id)
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `running out of tracks keeps the player resumable instead of tearing it down`() = runTest {
        val library = FakeLibrary(tracks(1))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        engine.finishTrack()
        runCurrent()

        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals("track1", player.currentTrack.first()?.id)
        assertFalse(engine.stopped)
        assertEquals(Duration.ZERO, player.position.first())
    }

    @Test
    fun `a file source is played from the file path`() = runTest {
        val library = FakeLibrary(tracks(5), sourceFor = { AudioSource.File("/music/${it.id}.mp3") })
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertEquals("/music/track1.mp3", engine.loaded.last().uri)
        assertTrue(engine.loaded.last().local)
        assertTrue(engine.loaded.last().headers.isEmpty())
    }

    @Test
    fun `a stream that keeps failing is retried past the old small limit`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        engine.failOnPlay = true
        val player = controller(library, engine, maxLoadRetries = Int.MAX_VALUE)

        player.play(list, 0)
        runCurrent()
        repeat(10) {
            advanceTimeBy(1.seconds)
            runCurrent()
        }
        assertTrue(engine.loaded.size > 5)

        engine.failOnPlay = false
        advanceTimeBy(1.seconds)
        runCurrent()

        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals("track1", player.currentTrack.first()?.id)
    }

    @Test
    fun `the engine receives accurate notification metadata`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 1)
        runCurrent()

        val request = engine.loaded.single()
        assertEquals("track2", request.mediaId)
        assertEquals("Track 2", request.title)
        assertEquals("Artist", request.artist)
        assertEquals(180_000L, request.durationMs)
    }

    @Test
    fun `a network source carries its headers to the engine`() = runTest {
        val library = FakeLibrary(tracks(5), sourceFor = {
            AudioSource.Network("stream/${it.id}", mapOf("Authorization" to "Bearer token"))
        })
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
    fun `an unresolvable new list leaves the playing track and queue untouched`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        library.failNextResolve(2)
        player.play(TrackList.Playlist("other"), 2)
        runCurrent()

        assertEquals("track1", player.currentTrack.first()?.id)
        assertEquals(4, player.queue.first().passiveQueue.size)
        assertEquals("track2", player.queue.first().passiveQueue[0].observe().first()?.id)
        assertEquals(1, engine.loaded.size)
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `play after a blocked auto advance moves to the waiting track`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        player.play(list, 0)
        runCurrent()

        library.failNextResolve(1)
        engine.finishTrack()
        runCurrent()
        assertEquals(PlayerState.PAUSED, player.state.first())

        player.play()
        runCurrent()

        assertEquals("track2", player.currentTrack.first()?.id)
        assertEquals("track2", engine.loaded.last().mediaId)
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `a source the library cannot resolve holds without tearing the queue down`() = runTest {
        val library = FakeLibrary(tracks(5), sourceFor = { AudioSource.Failed })
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertTrue(engine.loaded.isEmpty())
        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals("track1", player.currentTrack.first()?.id)
        assertEquals(Duration.ZERO, player.position.first())
    }
}
