/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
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

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageSortRequestTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val topRatedTracks = TrackList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "")

    private val topRatedAlbums = AlbumList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "")

    private class RecordingLibrary : FakeMediaLibrary() {
        val requests = mutableListOf<AbstractList<*>>()

        override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> {
            requests += list
            return super.getList(list)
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
        assertEquals(listOf(topRatedAlbums), library.requests.filterIsInstance<AlbumList>())
    }

    @Test
    fun `tracks page asks the library for the top rated sort`() {
        val library = render(AppPage.Tracks)
        assertEquals(listOf(topRatedTracks), library.requests.filterIsInstance<TrackList>())
    }
}
