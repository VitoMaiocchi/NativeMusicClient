/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that offline tracks play, online-only tracks wait in the queue and playback resumes when the connection returns.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OfflinePlaybackTest {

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

    private fun downloads(tracks: List<ch.vitomaiocchi.navidromeclient.interfaces.types.Track>) =
        tracks.map { it.copy(offline = true) }

    private fun fileSources(track: ch.vitomaiocchi.navidromeclient.interfaces.types.Track) =
        if (track.offline) AudioSource.File("/music/${track.id}.mp3")
        else AudioSource.Network("stream/${track.id}")

    private suspend fun PlaybackController.currentId() = currentTrack.first()?.id

    @Test
    fun `a downloaded track plays while the library is offline`() = runTest {
        val offline = MutableStateFlow(true)
        val library = FakeLibrary(downloads(tracks(3)), offline, ::fileSources)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals("track1", player.currentId())
        assertEquals("/music/track1.mp3", engine.loaded.last().uri)
        assertTrue(engine.loaded.last().local)

        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals(10.seconds, player.position.first())
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `a track that is not downloaded waits in the queue until the connection returns`() = runTest {
        val offline = MutableStateFlow(true)
        val library = FakeLibrary(tracks(5), offlineFlow = offline)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertTrue(engine.loaded.isEmpty())
        assertEquals(PlayerState.PAUSED, player.state.first())
        assertNull(player.currentId())
        assertEquals(5, player.queue.first().passiveQueue.size)

        offline.value = false
        runCurrent()

        assertEquals("stream/track1", engine.loaded.last().uri)
        assertEquals("track1", player.currentId())
        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals(4, player.queue.first().passiveQueue.size)
    }

    @Test
    fun `going offline pauses a stream and reconnecting resumes where it stopped`() = runTest {
        val offline = MutableStateFlow(false)
        val library = FakeLibrary(tracks(5), offlineFlow = offline)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()
        advanceTimeBy(20.seconds)
        runCurrent()
        assertEquals(20.seconds, player.position.first())
        assertEquals(1, engine.loaded.size)

        offline.value = true
        runCurrent()

        assertEquals(PlayerState.PAUSED, player.state.first())
        assertEquals(20.seconds, player.position.first())
        assertEquals(1, engine.loaded.size)

        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals(20.seconds, player.position.first())

        offline.value = false
        runCurrent()

        assertEquals(2, engine.loaded.size)
        assertEquals("stream/track1", engine.loaded.last().uri)
        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals(20.seconds, player.position.first())
    }

    @Test
    fun `next keeps a track that is only available online in the queue`() = runTest {
        val offline = MutableStateFlow(false)
        val library = FakeLibrary(tracks(5), offlineFlow = offline)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()
        offline.value = true
        runCurrent()

        player.next()
        runCurrent()

        assertEquals("track1", player.currentId())
        assertEquals(4, player.queue.first().passiveQueue.size)
        assertEquals("track2", player.queue.first().passiveQueue[0].observe().first()?.id)
        assertEquals(1, engine.loaded.size)
    }

    @Test
    fun `a track that ends offline waits for the next row instead of skipping it`() = runTest {
        val offline = MutableStateFlow(false)
        val library = FakeLibrary(tracks(5), offlineFlow = offline)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()
        offline.value = true
        runCurrent()

        engine.finishTrack()
        runCurrent()

        assertEquals("track1", player.currentId())
        assertEquals(4, player.queue.first().passiveQueue.size)
        assertEquals(PlayerState.PAUSED, player.state.first())

        offline.value = false
        runCurrent()

        assertEquals("track2", player.currentId())
        assertEquals(PlayerState.PLAYING, player.state.first())
        assertEquals(3, player.queue.first().passiveQueue.size)
    }

    @Test
    fun `a track flagged offline is playable even without a file source`() = runTest {
        val offline = MutableStateFlow(true)
        val library = FakeLibrary(downloads(tracks(3)), offlineFlow = offline)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()

        assertEquals("track1", player.currentId())
        assertEquals("stream/track1", engine.loaded.last().uri)
        assertEquals(1, engine.loaded.size)
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `a track the library serves from a file plays while offline`() = runTest {
        val offline = MutableStateFlow(true)
        val library = FakeLibrary(downloads(tracks(3)), offline, ::fileSources)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 1)
        runCurrent()

        assertEquals("track2", player.currentId())
        assertEquals("/music/track2.mp3", engine.loaded.single().uri)
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `a failure while offline does not spin the retry loop`() = runTest {
        val offline = MutableStateFlow(false)
        val library = FakeLibrary(tracks(5), offlineFlow = offline)
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)

        player.play(list, 0)
        runCurrent()
        offline.value = true
        runCurrent()
        engine.fail()
        runCurrent()

        advanceTimeBy(60.seconds)
        runCurrent()

        assertEquals(1, engine.loaded.size)
        assertEquals(PlayerState.PAUSED, player.state.first())
    }
}
