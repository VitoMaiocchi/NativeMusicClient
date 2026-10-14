package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The rows the fakes hand out. */
private val FlashAlbums: List<Album> =
    (1..20).map { Album("album$it", "Album $it", "Artist $it", "cover$it", "artist$it", 0) }

/** Holds its answer until the test releases it, so the wait can be inspected. */
private class GateLibrary : FakeMediaLibrary() {
    private val gate = CompletableDeferred<Unit>()

    fun release() = gate.complete(Unit)

    override fun getAlbums(sortType: SortType, sortOrder: SortOrder): Flow<LazyList<Album>> = flow {
        gate.await()
        emit(testLazyList(FlashAlbums))
    }
}

/**
 * Opening a screen whose rows are already in hand must not flash the loading
 * spinner. The spinner is earned only by a read that genuinely has to wait.
 *
 * The page is driven a frame at a time so the first moments after it opens can be
 * inspected: that is exactly when a warm read lands and a spinner must not appear.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoadingFlashTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val spinner = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    private fun open(library: MediaLibrary) {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Albums, newStack = true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, library, FakePlayer())
            }
        }
    }

    private fun spinnerShown(): Boolean =
        rule.onAllNodes(spinner).fetchSemanticsNodes().isNotEmpty()

    private fun contentShown(): Boolean =
        rule.onAllNodes(hasText("Albums")).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `a page that has not answered yet holds the spinner back at first`() {
        open(GateLibrary())

        // The first moments, where a warm read lands. The spinner is not due yet.
        repeat(3) { rule.mainClock.advanceTimeByFrame() }

        assertTrue("the spinner must not flash while a read is still in flight", !spinnerShown())
    }

    @Test
    fun `a page that keeps the wait is shown the spinner`() {
        open(GateLibrary())

        repeat(30) { rule.mainClock.advanceTimeByFrame() }

        assertTrue("a read still outstanding should show the spinner", spinnerShown())
    }

    @Test
    fun `a page whose rows are already in hand draws them, not the spinner`() {
        val gate = GateLibrary()
        open(gate)
        gate.release()
        repeat(5) { rule.mainClock.advanceTimeByFrame() }

        assertTrue("the albums should have been drawn", contentShown())
        assertTrue("a page with its rows in hand must not show the spinner", !spinnerShown())
    }
}
