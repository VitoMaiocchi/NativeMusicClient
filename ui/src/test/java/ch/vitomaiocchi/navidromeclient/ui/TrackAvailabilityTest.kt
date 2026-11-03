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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.screens.HomeScreen
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import ch.vitomaiocchi.navidromeclient.ui.util.inactive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class TrackLibrary(
    private val offlineMode: Boolean,
    private val tracks: List<Track>,
) : FakeMediaLibrary() {
    override fun offline(): Flow<Boolean> = flowOf(offlineMode)
    override fun tracksFor(list: TrackList): Flow<LazyList<Track>> = flowOf(testTrackList(tracks))
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrackAvailabilityTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun open(offlineMode: Boolean, vararg tracks: Track) {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Tracks, newStack = true)
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, TrackLibrary(offlineMode, tracks.toList()), FakePlayer())
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `a downloaded track is marked as available offline`() {
        open(false, testTrack(1).copy(offline = true))
        rule.onNodeWithContentDescription("Available offline").assertExists()
    }

    @Test
    fun `a track that is not downloaded is not marked`() {
        open(false, testTrack(1))
        rule.onNodeWithContentDescription("Available offline").assertDoesNotExist()
    }

    @Test
    fun `an offline track the library cannot serve is inactive`() {
        assertTrue(inactive(testTrack(1), offline = true))
    }

    @Test
    fun `a track the library can serve offline is active`() {
        assertFalse(inactive(testTrack(1).copy(offline = true), offline = true))
    }

    @Test
    fun `every track is active online`() {
        assertFalse(inactive(testTrack(1), offline = false))
    }
}
