package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The session's transport - what the notification, lock screen and Bluetooth
 * buttons call - must move the custom queue, not the engine's one-item playlist.
 * `SessionRoutingPlayer` turns those commands into these [MediaControls] calls;
 * the engine's ExoPlayer needs Android, so the routing is checked through the
 * seam [PlayerController] exposes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaControlsTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")

    private fun TestScope.controller(library: FakeLibrary, engine: FakeAudioEngine) =
        PlayerController(library, backgroundScope, { engine })

    private fun tracks(n: Int) = (1..n).map { testTrack(it) }

    @Test
    fun `play and pause from the session drive the queue`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        val controls: MediaControls = player
        player.play(list, 0)
        runCurrent()
        assertEquals(PlayerState.PLAYING, player.state.first())

        controls.onPause()
        assertEquals(PlayerState.PAUSED, player.state.first())

        controls.onPlay()
        assertEquals(PlayerState.PLAYING, player.state.first())
    }

    @Test
    fun `skipping from the session walks the queue`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        val controls: MediaControls = player
        player.play(list, 0)
        runCurrent()

        controls.onSeekToNext()
        runCurrent()
        assertEquals("track2", player.currentTrack.first()?.id)

        controls.onSeekToPrevious()
        runCurrent()
        assertEquals("track1", player.currentTrack.first()?.id)
    }

    @Test
    fun `seeking from the session moves within the track`() = runTest {
        val library = FakeLibrary(tracks(5))
        val engine = FakeAudioEngine { testScheduler.currentTime }
        val player = controller(library, engine)
        val controls: MediaControls = player
        player.play(list, 0)
        runCurrent()

        val half = player.duration.first().inWholeMilliseconds / 2
        controls.onSeekTo(half)

        assertEquals(half.milliseconds, player.position.first())
    }
}
