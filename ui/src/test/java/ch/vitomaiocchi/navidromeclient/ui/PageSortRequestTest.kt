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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.util.SortSelectorTag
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

    private val topRatedArtists = ArtistList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "")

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
    fun `albums page offers a sort selector`() {
        render(AppPage.Albums)
        rule.onNodeWithText("Starred").assertExists()
        rule.onNodeWithText("Recently Added").assertExists()
        rule.onNodeWithText("Recently Listened").assertExists()
    }

    @Test
    fun `choosing a sort on the albums page asks the library for it`() {
        val library = render(AppPage.Albums)
        rule.onNodeWithText("Starred").performClick()
        rule.waitForIdle()
        assertEquals(
            listOf(topRatedAlbums, AlbumList.Library(SortType.STARRED_DATE, SortOrder.DESCENDING, "")),
            library.requests.filterIsInstance<AlbumList>(),
        )
    }

    @Test
    fun `choosing a sort on the tracks page asks the library for it`() {
        val library = render(AppPage.Tracks)
        rule.onNodeWithText("Recently Added").performClick()
        rule.waitForIdle()
        assertEquals(
            listOf(topRatedTracks, TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")),
            library.requests.filterIsInstance<TrackList>(),
        )
    }

    @Test
    fun `album detail pages do not offer a sort selector`() {
        render(AppPage.Album("album1"))
        rule.onNodeWithTag(SortSelectorTag).assertDoesNotExist()
    }

    @Test
    fun `artists page asks the library for the top rated sort`() {
        val library = render(AppPage.Artists)
        assertEquals(listOf(topRatedArtists), library.requests.filterIsInstance<ArtistList>())
    }

    @Test
    fun `choosing a sort on the artists page asks the library for it`() {
        val library = render(AppPage.Artists)
        rule.onNodeWithText("Starred").performClick()
        rule.waitForIdle()
        assertEquals(
            listOf(topRatedArtists, ArtistList.Library(SortType.STARRED_DATE, SortOrder.DESCENDING, "")),
            library.requests.filterIsInstance<ArtistList>(),
        )
    }

    @Test
    fun `tracks page asks the library for the top rated sort`() {
        val library = render(AppPage.Tracks)
        assertEquals(listOf(topRatedTracks), library.requests.filterIsInstance<TrackList>())
    }
}
