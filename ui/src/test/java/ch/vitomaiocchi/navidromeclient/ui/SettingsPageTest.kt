package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.screens.AddCacheListButtonTag
import ch.vitomaiocchi.navidromeclient.ui.screens.SettingsPage
import ch.vitomaiocchi.navidromeclient.ui.screens.SettingsPageTag
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
/**
 * The settings tab's cache editor: picking a kind and then a sort becomes one priority the
 * library is asked to fill, a second pick appends rather than replaces, and removing a row
 * sends the rest. The fake reports the priorities back, so the page is checked against what
 * it actually submitted.
 */
class SettingsPageTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val starredTracks = TrackList.Library(SortType.STARRED_DATE, SortOrder.DESCENDING, "")

    private fun open(library: FakeMediaLibrary): FakeMediaLibrary {
        rule.setContent { NavidromeClientTheme { SettingsPage(library) } }
        rule.onNodeWithTag(SettingsPageTag).assertIsDisplayed()
        return library
    }

    @Test
    fun `picking tracks and starred sends one track priority`() {
        val library = open(FakeMediaLibrary())

        rule.onNodeWithTag(AddCacheListButtonTag).performClick()
        rule.onNodeWithText("Tracks").performClick()
        rule.onNodeWithText("Starred").performClick()

        assertEquals(listOf<Pair<AbstractList<*>, Int>>(starredTracks to 50), library.cacheSizes.value)
        assertEquals(listOf(4096), library.cacheBudget)
        rule.onNodeWithText("Tracks (starred)").assertIsDisplayed()
        rule.onNodeWithText("0 / 50 items · 0 MB").assertIsDisplayed()
    }

    @Test
    fun `a second list is appended to the first`() {
        val library = open(FakeMediaLibrary())

        rule.onNodeWithTag(AddCacheListButtonTag).performClick()
        rule.onNodeWithText("Tracks").performClick()
        rule.onNodeWithText("Top rated").performClick()
        rule.onNodeWithTag(AddCacheListButtonTag).performClick()
        rule.onNodeWithText("Playlists").performClick()

        assertEquals(
            listOf<Pair<AbstractList<*>, Int>>(
                TrackList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "") to 50,
                PlaylistList to 50,
            ),
            library.cacheSizes.value,
        )
        rule.onNodeWithText("Tracks (top rated)").assertIsDisplayed()
        rule.onNodeWithText("Playlists").assertIsDisplayed()
    }

    @Test
    fun `removing a row sends the priorities that are left`() {
        val library = open(FakeMediaLibrary())

        rule.onNodeWithTag(AddCacheListButtonTag).performClick()
        rule.onNodeWithText("Tracks").performClick()
        rule.onNodeWithText("Starred").performClick()
        rule.onNodeWithTag(AddCacheListButtonTag).performClick()
        rule.onNodeWithText("Playlists").performClick()

        rule.onNodeWithContentDescription("Remove Playlists").performClick()

        assertEquals(listOf<Pair<AbstractList<*>, Int>>(starredTracks to 50), library.cacheSizes.value)
        rule.onNodeWithText("Playlists").assertDoesNotExist()
    }
}
