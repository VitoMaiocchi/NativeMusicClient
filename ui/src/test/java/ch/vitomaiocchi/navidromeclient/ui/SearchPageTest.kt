package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.screens.SearchFieldTag
import ch.vitomaiocchi.navidromeclient.ui.screens.SearchRow
import ch.vitomaiocchi.navidromeclient.ui.screens.searchRows
import kotlin.time.Duration.Companion.minutes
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
 * The search tab: a query goes to the library after typing pauses, and the mixed
 * answer is split into one group per kind under its own heading. The grouping is
 * checked both as a plain list (what the page will draw) and on the running page.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchPageTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val track = testTrack(1)
    private val album = Album("albumX", "An Album", "Album Artist", "coverX", "artistX", 0)
    private val artist = Artist("artistX", "An Artist", "coverX")
    private val playlist = Playlist("playlistX", "A Playlist", "coverX", 3, 9.minutes)

    /** Hands back a fixed set of hits and remembers what it was asked. */
    private class SearchLibrary(private val hits: List<SearchResult>) : FakeMediaLibrary() {
        val queries = mutableListOf<String>()

        override fun search(query: String): Flow<LazyList<SearchResult>> {
            queries += query
            return flowOf(testLazyList(hits))
        }
    }

    private fun open(library: MediaLibrary): AppNavigationViewModel {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Search, newStack = true)
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, library, FakePlayer())
            }
        }
        return nav
    }

    // ---------- the flattening, without a screen ----------

    @Test
    fun `one heading per kind that has hits, in a fixed order`() {
        val rows = searchRows(
            testLazyList(
                listOf(
                    SearchResult.TrackResult(track),
                    SearchResult.AlbumResult(album),
                    SearchResult.ArtistResult(artist),
                    SearchResult.PlaylistResult(playlist),
                ),
            ),
        )

        assertEquals(
            listOf(
                SearchRow.Header("Tracks"), SearchRow.TrackRow(track),
                SearchRow.Header("Albums"), SearchRow.AlbumRow(album),
                SearchRow.Header("Artists"), SearchRow.ArtistRow(artist),
                SearchRow.Header("Playlists"), SearchRow.PlaylistRow(playlist),
            ),
            rows,
        )
    }

    @Test
    fun `a kind with no hits gets no heading`() {
        val rows = searchRows(testLazyList(listOf(SearchResult.TrackResult(track))))

        assertEquals(listOf(SearchRow.Header("Tracks"), SearchRow.TrackRow(track)), rows)
    }

    @Test
    fun `a missing or empty answer has no rows`() {
        assertTrue(searchRows(null).isEmpty())
        assertTrue(searchRows(testLazyList(emptyList<SearchResult>())).isEmpty())
    }

    // ---------- the running page ----------

    @Test
    fun `the page opens asking for a query`() {
        open(SearchLibrary(emptyList()))

        rule.onNodeWithText("Search your library").assertIsDisplayed()
    }

    @Test
    fun `a query draws every group and its hits`() {
        open(
            SearchLibrary(
                listOf(
                    SearchResult.TrackResult(track),
                    SearchResult.AlbumResult(album),
                    SearchResult.ArtistResult(artist),
                    SearchResult.PlaylistResult(playlist),
                ),
            ),
        )

        rule.onNodeWithTag(SearchFieldTag).performTextInput("hi")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("An Album").fetchSemanticsNodes().isNotEmpty()
        }

        listOf("Tracks", "Albums", "Artists", "Playlists").forEach {
            rule.onNodeWithText(it).assertIsDisplayed()
        }
        rule.onNodeWithText("Track 1").assertIsDisplayed()
        rule.onNodeWithText("An Artist").assertIsDisplayed()
        rule.onNodeWithText("A Playlist").assertIsDisplayed()
    }

    @Test
    fun `a query with no hits says so`() {
        open(SearchLibrary(emptyList()))

        rule.onNodeWithTag(SearchFieldTag).performTextInput("zzz")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("No results for \"zzz\"").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `the query sent is the trimmed one`() {
        val library = SearchLibrary(emptyList())
        open(library)

        rule.onNodeWithTag(SearchFieldTag).performTextInput("  hi  ")
        rule.waitUntil(timeoutMillis = 10_000) { library.queries.isNotEmpty() }

        assertEquals(listOf("hi"), library.queries)
    }

    @Test
    fun `tapping an album hit opens that album`() {
        val nav = open(SearchLibrary(listOf(SearchResult.AlbumResult(album))))

        rule.onNodeWithTag(SearchFieldTag).performTextInput("hi")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("An Album").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("An Album").performClick()

        assertEquals(AppPage.Album("albumX"), nav.pageStack.last())
    }

    @Test
    fun `tapping a track hit opens the album it sits on`() {
        val nav = open(SearchLibrary(listOf(SearchResult.TrackResult(track))))

        rule.onNodeWithTag(SearchFieldTag).performTextInput("hi")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Track 1").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Track 1").performClick()

        assertEquals(AppPage.Album(track.albumId), nav.pageStack.last())
    }
}
