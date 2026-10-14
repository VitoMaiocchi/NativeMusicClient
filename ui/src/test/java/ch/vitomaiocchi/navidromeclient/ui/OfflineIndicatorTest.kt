package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A library whose connectivity the test decides up front. The page chrome must mark every
 * title while the server is unreachable and stay quiet the rest of the time, and the mark
 * is glued to whichever title is on screen - the header's at the top, the bar's once the
 * page has scrolled - never drawn over it.
 */
private class OfflineLibrary(
    offline: Boolean,
    playlists: List<Playlist> = emptyList(),
) : FakeMediaLibrary(playlists) {
    private val offlineFlow = flowOf(offline)
    override fun offline(): Flow<Boolean> = offlineFlow
}

private fun playlists(count: Int): List<Playlist> = (1..count).map {
    Playlist(id = "playlist$it", name = "Playlist $it", coverArt = "cover$it", songCount = it, duration = 3.minutes)
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineIndicatorTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun open(offline: Boolean, playlists: List<Playlist> = emptyList()) {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Playlists, newStack = true)
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, OfflineLibrary(offline, playlists), FakePlayer())
            }
        }
    }

    private fun assertIndicatorBesideATitle() {
        val icon = rule.onNodeWithContentDescription("Offline").fetchSemanticsNode().boundsInRoot
        val title = rule.onAllNodesWithText("Playlists").fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .maxByOrNull { it.right }!!
        val beside = icon.left >= title.right && icon.top < title.bottom && icon.bottom > title.top
        assertTrue("offline mark $icon is not beside the title $title", beside)
    }

    @Test
    fun `an offline page shows the indicator`() {
        open(offline = true)
        rule.onNodeWithContentDescription("Offline").assertExists()
    }

    @Test
    fun `an online page shows no indicator`() {
        open(offline = false)
        rule.onNodeWithContentDescription("Offline").assertDoesNotExist()
    }

    @Test
    fun `scrolled all the way up the indicator sits beside the header title`() {
        open(offline = true)
        assertIndicatorBesideATitle()
    }

    @Test
    fun `scrolled down the indicator follows the pinned bar title`() {
        open(offline = true, playlists = playlists(40))
        repeat(2) { rule.onRoot().performTouchInput { swipeUp(startY = 650f, endY = 150f) } }
        rule.waitForIdle()
        val titles = rule.onAllNodesWithText("Playlists").fetchSemanticsNodes()
        assertTrue("page did not scroll, header title still composed: $titles", titles.size <= 1)
        assertIndicatorBesideATitle()
    }
}
