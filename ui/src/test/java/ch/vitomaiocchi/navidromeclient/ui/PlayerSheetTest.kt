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
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What the player draws on, read off the pixels: the page behind it, the mini row
 * along the bottom, and the colour the cover art lends both. A drawing bug is the
 * kind of thing a semantics tree cannot see, so these tests look at what was
 * actually painted rather than at what was composed.
 */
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

    /** The window as it was painted, row-major, and how wide a row is. */
    private fun painted(): Pair<IntArray, Int> {
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels to bitmap.width
    }

    /** How many pixels of [colour] lie between these two rows, inclusive of neither. */
    private fun countOf(pixels: IntArray, width: Int, colour: Int, fromRow: Int, toRow: Int) =
        pixels.copyOfRange(fromRow * width, toRow * width).count { it == colour }

    private fun pixel(pixels: IntArray, width: Int, x: Int, y: Int) = pixels[y * width + x]

    /** Puts a status bar's worth of inset on the window, the way a device has one. */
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
        // Clear of the column of content and of the bar at the bottom.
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
        // Below the page: the mini row sits just above the navigation bar.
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
        // The middle of the window, which the sheet covers and the page's own art does
        // not reach: no cover colour there until the sheet opens onto it.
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
        // The blurred cover starts at the top of the sheet, so the strip under the
        // status bar is tinted by it and never left as the bare background.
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
        // The top of the bar: above the cover and the text, so the row is the bar alone.
        val barRow = (1199 until 1600).firstOrNull { pixel(pixels, width, width - 1, it) == Surface }
        assertTrue("the bar does not reach the end of the row", barRow != null)
        val bar = (0 until width).map { pixel(pixels, width, it, barRow!!) }

        // Half played: the played half in the track's colour, and the rest filled right
        // up to the side of the screen rather than sized against what the first left.
        assertEquals(width / 2, bar.count { it == CoverBlue })
        assertEquals("the unplayed half does not fill the rest of the row", width / 2, bar.count { it == Surface })
    }

    /** A status bar tall enough to leave a strip of its own at the top of the window. */
    private val StatusBarPx = 72

    /** Cover art that is one flat colour, so the palette has nothing to choose between. */
    private class FlatLibrary(private val colour: Int, playlists: List<Playlist>) : FakeMediaLibrary(playlists) {
        private fun art(size: Int) = flowOf(
            CoverArt.Ready(
                Bitmap.createBitmap(size.coerceAtLeast(1), size.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    .apply { eraseColor(colour) },
            ),
        )

        override fun coverArt(track: Track, size: Int) = art(size)
        override fun coverArt(album: Album, size: Int) = art(size)
        override fun coverArt(artist: Artist, size: Int) = art(size)
        override fun coverArt(playlist: Playlist, size: Int) = art(size)
    }

    /** A track halfway through playing, so the mini row has a progress bar to colour. */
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
