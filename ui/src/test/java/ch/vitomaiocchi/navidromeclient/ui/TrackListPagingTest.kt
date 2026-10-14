package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A long tracklist has to draw every row, not just the ones whose tracks are
 * already cached. The rows the real library hands out resolve in two beats -
 * null while the page is still missing, then the track - so anything that takes
 * only the first emission loses the whole list past the cached page.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrackListPagingTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** Resolves the way the real loader does: nothing at first, then the track. */
    private class LazyTrackEntry(private val track: Track) : Entry<Track> {
        @Volatile
        private var cached: Track? = null

        override fun peek(): Track? = cached

        override fun observe(): Flow<Track?> = flow {
            emit(cached)
            cached = track
            emit(cached)
        }
    }

    /** A library whose only tracklist is long, and whose rows are not cached. */
    private class LazyLibrary(private val count: Int) : FakeMediaLibrary() {
        override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> =
            flowOf(TestLazyList((1..count).map { LazyTrackEntry(testTrack(it)) }))
    }

    /** A row already in hand, which fails the test if the UI ever observes it. */
    private class PeekedEntry(private val track: Track) : Entry<Track> {
        override fun peek(): Track = track
        override fun observe(): Flow<Track?> =
            throw AssertionError("an entry that peeked its value was observed")
    }

    /** A library whose rows are all in hand before anything is drawn. */
    private class PeekedLibrary(private val count: Int) : FakeMediaLibrary() {
        override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> =
            flowOf(TestLazyList((1..count).map { PeekedEntry(testTrack(it)) }))
    }

    /** A row that has not been read yet and whose read has not come back. */
    private class PendingEntry : Entry<Track> {
        override fun peek(): Track? = null
        override fun observe(): Flow<Track?> = emptyFlow()
    }

    /** A library whose tracklist can be re-emitted the way a refresh re-emits it. */
    private class RefreshableLibrary : FakeMediaLibrary() {
        val lists = MutableStateFlow<LazyList<Track>>(TestLazyList(emptyList()))
        override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> = lists
    }

    @Test
    fun `every row of a long tracklist resolves, however far down it sits`() {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Tracks, newStack = true)
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, LazyLibrary(count = 60), FakePlayer())
            }
        }
        rule.waitForIdle()

        // The first row is drawn even though its track only arrives on the second beat.
        rule.onNodeWithText("Track 1").assertIsDisplayed()

        // The last row is still there: the list is the whole tracklist, not a page of it.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Track 60"))
        rule.onNodeWithText("Track 60").assertIsDisplayed()
    }

    @Test
    fun `a row already in hand is drawn without being observed`() {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Tracks, newStack = true)
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, PeekedLibrary(count = 3), FakePlayer())
            }
        }
        rule.waitForIdle()

        // Every row is in hand, so the UI peeks all of them; none may be observed.
        rule.onNodeWithText("Track 1").assertIsDisplayed()
        rule.onNodeWithText("Track 3").assertIsDisplayed()
    }

    @Test
    fun `a refreshed list does not blank a row it already resolved`() {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Tracks, newStack = true)
        val library = RefreshableLibrary()
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, library, FakePlayer())
            }
        }

        // First the rows resolve, the way the real loader does it.
        library.lists.value = TestLazyList((1..3).map { LazyTrackEntry(testTrack(it)) })
        rule.waitForIdle()
        rule.onNodeWithText("Track 1").assertIsDisplayed()

        // A refresh re-emits the same rows as fresh entries that peek nothing and
        // whose read has not come back. The row already knows its track, so it must
        // keep drawing it: no blink while the new list settles.
        library.lists.value = TestLazyList((1..3).map { PendingEntry() })
        rule.waitForIdle()
        rule.onNodeWithText("Track 1").assertIsDisplayed()
        rule.onNodeWithText("Track 3").assertIsDisplayed()
    }
}
