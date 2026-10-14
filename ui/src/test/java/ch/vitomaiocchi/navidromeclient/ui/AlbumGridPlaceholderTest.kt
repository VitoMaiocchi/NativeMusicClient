package ch.vitomaiocchi.navidromeclient.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumArt
import ch.vitomaiocchi.navidromeclient.ui.util.cover
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The gray cover placeholder has to be there before there is anything to draw in
 * its square: while the cover art is still loading, and - the case this guards -
 * while the album itself has not been fetched yet, so a lazy grid row that has an
 * entry but no value still holds the shape of a tile instead of opening a hole.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AlbumGridPlaceholderTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val surface = 0xFF1E1E1E.toInt()

    /** An entry that never resolves, the way one whose page is still on the way looks. */
    private class PendingAlbumEntry : Entry<Album> {
        override fun peek(): Album? = null
        override fun observe(): Flow<Album?> = flow { emit(null) }
    }

    private class PendingAlbumLibrary : FakeMediaLibrary() {
        override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Album>> =
            flowOf(TestLazyList((1..8).map { PendingAlbumEntry() }))
    }

    /** Always "still loading", so nothing but the placeholder can be drawn. */
    private class LoadingLibrary : FakeMediaLibrary() {
        override fun coverArt(track: Track, size: Int): Flow<CoverArt> = flowOf(CoverArt.Loading)
        override fun coverArt(album: Album, size: Int): Flow<CoverArt> = flowOf(CoverArt.Loading)
        override fun coverArt(artist: Artist, size: Int): Flow<CoverArt> = flowOf(CoverArt.Loading)
        override fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt> = flowOf(CoverArt.Loading)
    }

    private fun painted(): IntArray {
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels
    }

    /** Several thousand pixels: one tile alone is tens of thousands. */
    private fun IntArray.surfacePixels(): Int = count { it == surface }

    @Test
    fun `an album whose entry is still on the way shows the gray placeholder`() {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Albums, newStack = true)
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, PendingAlbumLibrary(), FakePlayer())
            }
        }
        rule.waitForIdle()

        val count = painted().surfacePixels()
        assertTrue(
            "expected the grid to fill its unresolved tiles with the gray placeholder, found $count gray pixels",
            count > 5_000,
        )
    }

    @Test
    fun `a cover that is still loading shows the gray placeholder underneath`() {
        val album = Album(
            id = "album1", name = "Album 1", artist = "Artist 1",
            artistId = "artist1", coverArt = "cover1", userRating = 0,
        )
        rule.setContent {
            NavidromeClientTheme {
                Box(Modifier.fillMaxSize().background(Color.Red)) {
                    AlbumArt(album.cover, LoadingLibrary(), Modifier.size(120.dp))
                }
            }
        }
        rule.waitForIdle()

        val pixels = painted()
        assertTrue(
            "expected the loading cover to sit on the gray placeholder, found ${pixels.surfacePixels()} gray pixels",
            pixels.surfacePixels() > 5_000,
        )
    }
}
