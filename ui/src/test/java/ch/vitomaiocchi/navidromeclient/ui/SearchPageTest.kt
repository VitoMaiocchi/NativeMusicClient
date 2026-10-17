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
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.screens.SearchFieldTag
import ch.vitomaiocchi.navidromeclient.ui.screens.SearchRow
import ch.vitomaiocchi.navidromeclient.ui.screens.searchRows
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
/**
 * The search tab: a query goes to the library after typing pauses, and the three typed answers
 * are split into one group per kind under its own heading. The grouping is checked both as a
 * plain list and on the running page.
 */
class SearchPageTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val track = testTrack(1)
    private val album = Album("albumX", "coverX", "An Album", "Album Artist", "artistX", 0)
    private val artist = Artist("artistX", "coverX", "An Artist")

    /** Records the query each kind was read with, as that is what the page sends. */
    private class SearchLibrary(
        private val trackHits: List<Track> = emptyList(),
        private val albumHits: List<Album> = emptyList(),
        private val artistHits: List<Artist> = emptyList(),
    ) : FakeMediaLibrary() {
        val trackQueries = mutableListOf<String>()
        val albumQueries = mutableListOf<String>()
        val artistQueries = mutableListOf<String>()

        override fun tracksFor(list: TrackList): Flow<LazyList<Track>> {
            (list as? TrackList.Library)?.let { trackQueries += it.query }
            return flowOf(testLazyList(trackHits))
        }

        override fun albumsFor(list: AlbumList): Flow<LazyList<Album>> {
            (list as? AlbumList.Library)?.let { albumQueries += it.query }
            return flowOf(testLazyList(albumHits))
        }

        override fun artistsFor(list: ArtistList): Flow<LazyList<Artist>> {
            (list as? ArtistList.Library)?.let { artistQueries += it.query }
            return flowOf(testLazyList(artistHits))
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

    @Test
    fun `one heading per kind that has hits, in a fixed order`() {
        val tracks = testLazyList(listOf(track))
        val albums = testLazyList(listOf(album))
        val artists = testLazyList(listOf(artist))

        val rows = searchRows(tracks, albums, artists)

        assertEquals(
            listOf(
                SearchRow.Header("Tracks"), SearchRow.TrackRow(tracks[0]),
                SearchRow.Header("Albums"), SearchRow.AlbumRow(albums[0]),
                SearchRow.Header("Artists"), SearchRow.ArtistRow(artists[0]),
            ),
            rows,
        )
    }

    @Test
    fun `a kind with no hits gets no heading`() {
        val tracks = testLazyList(listOf(track))

        val rows = searchRows(tracks, testLazyList(emptyList<Album>()), testLazyList(emptyList<Artist>()))

        assertEquals(listOf(SearchRow.Header("Tracks"), SearchRow.TrackRow(tracks[0])), rows)
    }

    @Test
    fun `a missing or empty answer has no rows`() {
        assertTrue(searchRows(null, null, null).isEmpty())
        assertTrue(searchRows(testLazyList(emptyList()), testLazyList(emptyList()), testLazyList(emptyList())).isEmpty())
    }

    @Test
    fun `the page opens asking for a query`() {
        open(SearchLibrary())

        rule.onNodeWithText("Search your library").assertIsDisplayed()
    }

    @Test
    fun `a query draws every group and its hits`() {
        open(SearchLibrary(trackHits = listOf(track), albumHits = listOf(album), artistHits = listOf(artist)))

        rule.onNodeWithTag(SearchFieldTag).performTextInput("hi")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("An Album").fetchSemanticsNodes().isNotEmpty()
        }

        listOf("Tracks", "Albums", "Artists").forEach {
            rule.onNodeWithText(it).assertIsDisplayed()
        }
        rule.onNodeWithText("Track 1").assertIsDisplayed()
        rule.onNodeWithText("An Artist").assertIsDisplayed()
    }

    @Test
    fun `a kind with no hits draws no heading`() {
        open(SearchLibrary(trackHits = listOf(track)))

        rule.onNodeWithTag(SearchFieldTag).performTextInput("hi")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Track 1").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("Tracks").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("Albums").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("Artists").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a query with no hits says so`() {
        open(SearchLibrary())

        rule.onNodeWithTag(SearchFieldTag).performTextInput("zzz")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("No results for \"zzz\"").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `the query sent is the trimmed one`() {
        val library = SearchLibrary()
        open(library)

        rule.onNodeWithTag(SearchFieldTag).performTextInput("  hi  ")
        rule.waitUntil(timeoutMillis = 10_000) { library.trackQueries.isNotEmpty() }

        assertEquals(listOf("hi"), library.trackQueries)
        assertEquals(listOf("hi"), library.albumQueries)
        assertEquals(listOf("hi"), library.artistQueries)
    }

    @Test
    fun `tapping an album hit opens that album`() {
        val nav = open(SearchLibrary(albumHits = listOf(album)))

        rule.onNodeWithTag(SearchFieldTag).performTextInput("hi")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("An Album").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("An Album").performClick()

        assertEquals(AppPage.Album("albumX"), nav.pageStack.last())
    }

    @Test
    fun `tapping a track hit opens the album it sits on`() {
        val nav = open(SearchLibrary(trackHits = listOf(track)))

        rule.onNodeWithTag(SearchFieldTag).performTextInput("hi")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Track 1").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Track 1").performClick()

        assertEquals(AppPage.Album(track.albumId), nav.pageStack.last())
    }
}
