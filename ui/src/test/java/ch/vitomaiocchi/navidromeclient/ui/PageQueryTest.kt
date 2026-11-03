/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.util.QueryFieldTag
import ch.vitomaiocchi.navidromeclient.ui.util.SearchButtonTag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageQueryTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun resetPages() = clearQueries()

    @After
    fun clearPages() = clearQueries()

    private fun clearQueries() {
        AppPage.Tracks.query = ""
        AppPage.Albums.query = ""
        AppPage.Artists.query = ""
    }

    private open class RecordingLibrary : FakeMediaLibrary() {
        val requests = mutableListOf<AbstractList<*>>()

        override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> {
            requests += list
            return super.getList(list)
        }
    }

    private class LongTracksLibrary : RecordingLibrary() {
        override fun tracksFor(list: TrackList): Flow<LazyList<Track>> =
            flowOf(testTrackList((1..300).map { testTrack(it) }))
    }

    private fun render(page: AppPage, library: RecordingLibrary = RecordingLibrary()): RecordingLibrary {
        val nav = AppNavigationViewModel()
        nav.pushPage(page, newStack = true)
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, library, FakePlayer())
            }
        }
        rule.waitForIdle()
        return library
    }

    private fun openSearch() = rule.onNodeWithTag(SearchButtonTag).performClick()

    private fun openSearchInTitleBar() = rule.onAllNodesWithTag(SearchButtonTag)
        .onLast()
        .performClick()

    private fun RecordingLibrary.awaitsQuery(query: String) = rule.waitUntil(timeoutMillis = 10_000) {
        requests.any {
            (it as? AlbumList.Library)?.query == query ||
                (it as? TrackList.Library)?.query == query ||
                (it as? ArtistList.Library)?.query == query
        }
    }

    @Test
    fun `the albums page asks the library for the typed query`() {
        val library = render(AppPage.Albums)
        openSearch()
        rule.onNodeWithTag(QueryFieldTag).performTextInput("  hi  ")
        library.awaitsQuery("hi")
        assertEquals(
            AlbumList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "hi"),
            library.requests.filterIsInstance<AlbumList>().last(),
        )
    }

    @Test
    fun `the tracks page asks the library for the typed query`() {
        val library = render(AppPage.Tracks)
        openSearch()
        rule.onNodeWithTag(QueryFieldTag).performTextInput("hi")
        library.awaitsQuery("hi")
        assertEquals(
            TrackList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "hi"),
            library.requests.filterIsInstance<TrackList>().last(),
        )
    }

    @Test
    fun `the artists page asks the library for the typed query`() {
        val library = render(AppPage.Artists)
        openSearch()
        rule.onNodeWithTag(QueryFieldTag).performTextInput("hi")
        library.awaitsQuery("hi")
        assertEquals(
            ArtistList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "hi"),
            library.requests.filterIsInstance<ArtistList>().last(),
        )
    }

    @Test
    fun `a query is kept per page`() {
        render(AppPage.Albums)
        openSearch()
        rule.onNodeWithTag(QueryFieldTag).performTextInput("hi")
        rule.waitForIdle()
        assertEquals("hi", AppPage.Albums.query)
        assertEquals("", AppPage.Tracks.query)
        assertEquals("", AppPage.Artists.query)
    }

    @Test
    fun `the search field is hidden until the search icon is tapped`() {
        render(AppPage.Tracks)
        rule.onNodeWithTag(QueryFieldTag).assertDoesNotExist()
        openSearch()
        rule.onNodeWithTag(QueryFieldTag).assertIsDisplayed()
    }

    @Test
    fun `closing the search field clears the query and restores the title`() {
        val library = render(AppPage.Artists)
        openSearch()
        rule.onNodeWithTag(QueryFieldTag).performTextInput("hi")
        library.awaitsQuery("hi")
        rule.onNodeWithContentDescription("Close search").performClick()
        rule.waitForIdle()
        assertEquals("", AppPage.Artists.query)
        rule.onNodeWithTag(QueryFieldTag).assertDoesNotExist()
        rule.onNodeWithTag(SearchButtonTag).assertIsDisplayed()
    }

    @Test
    fun `the title bar searches while the page is scrolled`() {
        val library = render(AppPage.Tracks, LongTracksLibrary())
        repeat(4) {
            rule.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }
            rule.waitForIdle()
        }
        rule.onNodeWithTag(QueryFieldTag).assertDoesNotExist()
        openSearchInTitleBar()
        rule.onNodeWithTag(QueryFieldTag).performTextInput("hi")
        library.awaitsQuery("hi")
        assertEquals("hi", AppPage.Tracks.query)
    }

    @Test
    fun `there is no search tab`() {
        render(AppPage.Tracks)
        rule.onNodeWithText("Search").assertDoesNotExist()
    }
}
