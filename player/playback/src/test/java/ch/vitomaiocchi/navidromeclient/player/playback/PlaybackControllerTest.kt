/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Behaviour tests for the playback controller: start, advance, restart, offline gating, restore and queue edits.
*/

package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.audio.EngineEvent
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.QueueSlice
import ch.vitomaiocchi.navidromeclient.player.queue.QueuePlayer
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackControllerTest {

    private val list = TrackList.Album("album")

    private fun tracks(): List<Track> = listOf(track("t0"), track("t1"), track("t2"), track("t3"))

    private fun library(tracks: List<Track>): FakeLibrary = FakeLibrary().apply { put(list, tracks) }

    private fun playerTest(
        library: FakeLibrary,
        store: FakeStore = FakeStore(),
        engine: FakeEngine = FakeEngine(),
        body: suspend TestScope.(PlaybackController) -> Unit,
    ) = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val controller = PlaybackController(
            library = library,
            engine = engine,
            playerQueue = QueuePlayer(library, store, this, dispatcher),
            store = store,
            scope = this,
            persistDispatcher = dispatcher,
            resolveDispatcher = dispatcher,
        )
        advanceUntilIdle()
        try {
            body(controller)
        } finally {
            controller.release()
            advanceUntilIdle()
        }
    }

    @Test
    fun `play loads the requested track and starts playing`() {
        val engine = FakeEngine()
        playerTest(library(tracks()), engine = engine) { controller ->
            controller.play(list, 1)
            advanceUntilIdle()

            assertEquals("t1", controller.currentTrack.first()?.id)
            assertEquals(listOf("t1"), engine.loaded.map { it.mediaId })
            assertEquals(PlayerState.BUFFERING, controller.state.first())

            engine.emit(EngineEvent.Ready)
            advanceUntilIdle()

            assertEquals(PlayerState.PLAYING, controller.state.first())
            assertTrue(engine.playing)
        }
    }

    @Test
    fun `ended advances to the next queue track`() {
        val engine = FakeEngine()
        playerTest(library(tracks()), engine = engine) { controller ->
            controller.play(list, 0)
            advanceUntilIdle()
            engine.emit(EngineEvent.Ready)
            advanceUntilIdle()

            engine.emit(EngineEvent.Ended)
            advanceUntilIdle()

            assertEquals("t1", controller.currentTrack.first()?.id)
            assertEquals(listOf("t0", "t1"), engine.loaded.map { it.mediaId })
        }
    }

    @Test
    fun `ended on the last track pauses at the start`() {
        val engine = FakeEngine()
        playerTest(library(tracks()), engine = engine) { controller ->
            controller.play(list, 3)
            advanceUntilIdle()
            engine.emit(EngineEvent.Ready)
            advanceUntilIdle()

            engine.emit(EngineEvent.Ended)
            advanceUntilIdle()

            assertEquals(PlayerState.PAUSED, controller.state.first())
            assertEquals(1, engine.loaded.size)
            assertEquals(0L, engine.positionMs)
        }
    }

    @Test
    fun `pause and play reuse the loaded track`() {
        val engine = FakeEngine()
        playerTest(library(tracks()), engine = engine) { controller ->
            controller.play(list, 0)
            advanceUntilIdle()
            engine.emit(EngineEvent.Ready)
            advanceUntilIdle()

            controller.pause()
            advanceUntilIdle()
            assertFalse(engine.playing)
            assertEquals(PlayerState.PAUSED, controller.state.first())

            controller.play()
            advanceUntilIdle()
            assertTrue(engine.playing)
            assertEquals(1, engine.loaded.size)
            assertEquals(PlayerState.PLAYING, controller.state.first())
        }
    }

    @Test
    fun `previous without history restarts the current track`() {
        val engine = FakeEngine()
        playerTest(library(tracks()), engine = engine) { controller ->
            controller.play(list, 0)
            advanceUntilIdle()
            engine.emit(EngineEvent.Ready)
            advanceUntilIdle()

            controller.previous()
            advanceUntilIdle()

            assertEquals(2, engine.loaded.size)
            assertEquals("t0", engine.loaded.last().mediaId)
        }
    }

    @Test
    fun `offline holds the track and resumes when the library is online again`() {
        val engine = FakeEngine()
        val library = library(tracks())
        library.offlineState.value = true
        playerTest(library, engine = engine) { controller ->
            controller.play(list, 0)
            advanceUntilIdle()

            assertEquals(PlayerState.PAUSED, controller.state.first())
            assertFalse(engine.playing)
            assertEquals(0, engine.loaded.size)

            library.offlineState.value = false
            advanceUntilIdle()

            assertEquals(1, engine.loaded.size)
            assertEquals("t0", engine.loaded.first().mediaId)
            engine.emit(EngineEvent.Ready)
            advanceUntilIdle()
            assertEquals(PlayerState.PLAYING, controller.state.first())
        }
    }

    @Test
    fun `restore resumes the saved position`() {
        val engine = FakeEngine()
        val store = FakeStore().apply {
            queue = PersistedQueue(
                trackList = list,
                current = track("t2"),
                history = emptyList(),
                activeQueue = emptyList(),
                passiveQueue = listOf(QueueSlice.TrackListSlice(3, 4)),
            )
            playback = PersistedPlayback(30.seconds, true)
        }

        playerTest(library(tracks()), store = store, engine = engine) { controller ->
            assertEquals("t2", controller.currentTrack.first()?.id)
            assertEquals(1, engine.loaded.size)
            assertEquals(30_000L, engine.seeks.last())
            assertTrue(engine.playing)
            assertEquals(PlayerState.BUFFERING, controller.state.first())

            engine.emit(EngineEvent.Ready)
            advanceUntilIdle()
            assertEquals(PlayerState.PLAYING, controller.state.first())
        }
    }

    @Test
    fun `a paused restore does not start playback`() {
        val engine = FakeEngine()
        val store = FakeStore().apply {
            queue = PersistedQueue(
                trackList = list,
                current = track("t2"),
                history = emptyList(),
                activeQueue = emptyList(),
                passiveQueue = emptyList(),
            )
            playback = PersistedPlayback(12.seconds, false)
        }

        playerTest(library(tracks()), store = store, engine = engine) { controller ->
            assertEquals("t2", controller.currentTrack.first()?.id)
            assertEquals(0, engine.loaded.size)
            assertFalse(engine.playing)
            assertEquals(PlayerState.PAUSED, controller.state.first())
        }
    }

    @Test
    fun `queue edits do not restart playback`() {
        val engine = FakeEngine()
        playerTest(library(tracks()), engine = engine) { controller ->
            controller.play(list, 0)
            advanceUntilIdle()
            engine.emit(EngineEvent.Ready)
            advanceUntilIdle()

            controller.queueAdd(track("queued"))
            advanceUntilIdle()

            assertEquals(1, engine.loaded.size)
            assertEquals("t0", controller.currentTrack.first()?.id)
            assertEquals(PlayerState.PLAYING, controller.state.first())
        }
    }
}
