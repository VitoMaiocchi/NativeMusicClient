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

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
/**
 * A long tracklist has to draw every row, not just the ones whose tracks are already
 * cached. The rows the real library hands out resolve in two beats - null while the page is
 * still missing, then the track - so anything that takes only the first emission loses the
 * whole list past the cached page.
 */
class TrackListPagingTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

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

    private class LazyLibrary(private val count: Int) : FakeMediaLibrary() {
        override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> =
            flowOf(TestLazyList((1..count).map { LazyTrackEntry(testTrack(it)) }))
    }

    private class PeekedEntry(private val track: Track) : Entry<Track> {
        override fun peek(): Track = track
        override fun observe(): Flow<Track?> =
            throw AssertionError("an entry that peeked its value was observed")
    }

    private class PeekedLibrary(private val count: Int) : FakeMediaLibrary() {
        override fun getTracks(trackList: TrackList): Flow<LazyList<Track>> =
            flowOf(TestLazyList((1..count).map { PeekedEntry(testTrack(it)) }))
    }

    private class PendingEntry : Entry<Track> {
        override fun peek(): Track? = null
        override fun observe(): Flow<Track?> = emptyFlow()
    }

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

        rule.onNodeWithText("Track 1").assertIsDisplayed()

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

        library.lists.value = TestLazyList((1..3).map { LazyTrackEntry(testTrack(it)) })
        rule.waitForIdle()
        rule.onNodeWithText("Track 1").assertIsDisplayed()

        library.lists.value = TestLazyList((1..3).map { PendingEntry() })
        rule.waitForIdle()
        rule.onNodeWithText("Track 1").assertIsDisplayed()
        rule.onNodeWithText("Track 3").assertIsDisplayed()
    }
}
