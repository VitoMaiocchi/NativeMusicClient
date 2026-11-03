/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.screens.formatDuration
import ch.vitomaiocchi.navidromeclient.ui.screens.seekFraction
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSheetTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun playlistRows() = listOf(Playlist("p1", "Recently Added", "p1", 5, Duration.ZERO))

    private fun render(content: @Composable () -> Unit) {
        rule.setContent { NavidromeClientTheme { content() } }
        rule.waitForIdle()
    }

    private fun painted(): Pair<IntArray, Int> {
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels to bitmap.width
    }

    private fun countOf(pixels: IntArray, width: Int, colour: Int, fromRow: Int, toRow: Int) =
        pixels.copyOfRange(fromRow * width, toRow * width).count { it == colour }

    private fun pixel(pixels: IntArray, width: Int, x: Int, y: Int) = pixels[y * width + x]

    private fun statusBar(px: Int) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
            .build()
        rule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, insets)
        }
        rule.waitForIdle()
    }

    private val CoverBlue = 0xFF0000FF.toInt()
    private val Surface = 0xFF1E1E1E.toInt()

    @Test
    fun `the page is black behind its content`() {
        render { HomeScreen(AppNavigationViewModel(), FakeMediaLibrary(playlistRows()), FakePlayer()) }

        val (pixels, width) = painted()
        assertEquals(0xFF000000.toInt(), pixels[900 * width + 400])
        assertEquals(0xFF000000.toInt(), pixels[900 * width + 750])
        assertEquals(0xFF000000.toInt(), pixels[600 * width + 400])
    }

    @Test
    fun `the mini player shows the cover in its colour`() {
        val track = testTrack(1)
        render {
            HomeScreen(
                AppNavigationViewModel(),
                FlatLibrary(android.graphics.Color.BLUE, playlistRows()),
                HalfPlayedPlayer(track),
            )
        }

        val (pixels, width) = painted()
        assertTrue(
            "no cover-coloured pixel in the mini row",
            countOf(pixels, width, CoverBlue, 1200, 1600) > 0,
        )
        assertTrue("no bare surface in the mini row", countOf(pixels, width, Surface, 1200, 1600) > 0)
    }

    @Test
    fun `the expanded sheet carries the cover colour`() {
        val nav = AppNavigationViewModel()
        render {
            HomeScreen(
                nav,
                FlatLibrary(android.graphics.Color.BLUE, playlistRows()),
                HalfPlayedPlayer(testTrack(1)),
            )
        }
        val (before, beforeWidth) = painted()
        assertEquals(0, countOf(before, beforeWidth, CoverBlue, 400, 900))

        nav.changePlayerState(PlayerSheet.Expanded)
        rule.waitForIdle()

        val (after, afterWidth) = painted()
        assertTrue("the sheet was not tinted", countOf(after, afterWidth, CoverBlue, 400, 900) > 0)
    }

    @Test
    fun `the sheet is painted over the strip the status bar sits on`() {
        val nav = AppNavigationViewModel()
        render {
            HomeScreen(
                nav,
                FlatLibrary(android.graphics.Color.BLUE, playlistRows()),
                HalfPlayedPlayer(testTrack(1)),
            )
        }
        nav.changePlayerState(PlayerSheet.Expanded)
        rule.waitForIdle()
        statusBar(StatusBarPx)

        val (pixels, width) = painted()
        for (y in 0 until StatusBarPx) {
            assertTrue(
                "the strip under the status bar is bare at row $y",
                pixel(pixels, width, width / 2, y) and 0xFF != 0,
            )
        }
    }

    @Test
    fun `the mini player's bar fills the width the cover does not`() {
        render {
            HomeScreen(
                AppNavigationViewModel(),
                FlatLibrary(android.graphics.Color.BLUE, playlistRows()),
                HalfPlayedPlayer(testTrack(1)),
            )
        }

        val (pixels, width) = painted()
        val barRow = (1199 until 1600).firstOrNull { pixel(pixels, width, width - 1, it) == Surface }
        assertTrue("the bar does not reach the end of the row", barRow != null)
        val bar = (0 until width).map { pixel(pixels, width, it, barRow!!) }

        assertEquals(width / 2, bar.count { it == CoverBlue })
        assertEquals("the unplayed half does not fill the rest of the row", width / 2, bar.count { it == Surface })
    }

    @Test
    fun `a tap on the seek bar maps onto the drawn track`() {
        val radius = 6f
        val width = 200

        assertEquals(0f, seekFraction(radius, width, radius), 0.0001f)
        assertEquals(0.5f, seekFraction(radius + (width - 2 * radius) / 2f, width, radius), 0.0001f)
        assertEquals(1f, seekFraction(width - radius, width, radius), 0.0001f)
        assertEquals(0f, seekFraction(0f, width, radius), 0.0001f)
        assertEquals(1f, seekFraction(width.toFloat(), width, radius), 0.0001f)
        assertEquals(0f, seekFraction(10f, 5, radius), 0.0001f)
    }

    @Test
    fun `long tracks count hours`() {
        assertEquals("00:00", formatDuration(Duration.ZERO))
        assertEquals("03:07", formatDuration(187.seconds))
        assertEquals("59:59", formatDuration(3599.seconds))
        assertEquals("1:00:00", formatDuration(3600.seconds))
        assertEquals("2:03:04", formatDuration(7384.seconds))
    }

    private val StatusBarPx = 72

    private class FlatLibrary(private val colour: Int, playlists: List<Playlist>) : FakeMediaLibrary(playlists) {
        private fun art(size: Int) = flowOf(
            CoverArt.Ready(
                Bitmap.createBitmap(size.coerceAtLeast(1), size.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    .apply { eraseColor(colour) },
            ),
        )

        override fun coverArt(item: MediaItem, size: Int) = art(size)
    }

    private class HalfPlayedPlayer(private val track: Track) : Player {
        override val state: Flow<PlayerState> = flowOf(PlayerState.PLAYING)
        override val currentTrack: Flow<Track?> = flowOf(track)
        override val position: Flow<Duration> = flowOf(track.duration / 2)
        override val duration: Flow<Duration> = flowOf(track.duration)
        override val queue: Flow<Queue> = flowOf(
            Queue(
                trackList = TrackList.Empty,
                current = null,
                activeQueue = testLazyList(emptyList()),
                passiveQueue = testLazyList(emptyList()),
            ),
        )

        override fun play(trackList: TrackList, index: Int) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekTo(position: Duration) = Unit
        override fun queueAdd(track: Track) = Unit
        override fun queueMove(from: Int, to: Int) = Unit
        override fun queueRemove(index: Int) = Unit
    }
}
