package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import kotlinx.coroutines.flow.Flow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The ui does not order anything itself; it names a sort and the library does the
 * rest. The albums and tracks pages are meant to open on TOP_RATED, so this pins
 * the sort the pages ask for rather than what they end up drawing.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageSortRequestTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val topRated = TrackList.Library(SortType.TOP_RATED, SortOrder.DESCENDING)

    /** Writes down every sort the ui asks for, then defers to the fake backend. */
    private class RecordingLibrary : FakeMediaLibrary() {
        val albumSorts = mutableListOf<Pair<SortType, SortOrder>>()
        val trackLists = mutableListOf<TrackList>()

        override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Album>> {
            albumSorts += sortType to sortOrder
            return super.getAlbums(sortType, sortOrder)
        }

        override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> {
            trackLists += trackList
            return super.getTracks(trackList)
        }
    }

    private fun render(page: AppPage): RecordingLibrary {
        val nav = AppNavigationViewModel()
        nav.pushPage(page, newStack = true)
        val library = RecordingLibrary()
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, library, FakePlayer())
            }
        }
        rule.waitForIdle()
        return library
    }

    @Test
    fun `albums page asks the library for the top rated sort`() {
        val library = render(AppPage.Albums)
        assertEquals(listOf(SortType.TOP_RATED to SortOrder.DESCENDING), library.albumSorts)
    }

    @Test
    fun `tracks page asks the library for the top rated sort`() {
        val library = render(AppPage.Tracks)
        assertEquals(listOf(topRated), library.trackLists)
    }
}
