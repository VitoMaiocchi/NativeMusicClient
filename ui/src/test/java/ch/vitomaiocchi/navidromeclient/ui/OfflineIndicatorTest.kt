package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A library whose connectivity the test decides up front. */
private class OfflineLibrary(offline: Boolean) : FakeMediaLibrary() {
    private val offlineFlow = flowOf(offline)
    override fun offline(): Flow<Boolean> = offlineFlow
}

/**
 * The page chrome must mark every title while the server is unreachable, and
 * stay quiet the rest of the time.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineIndicatorTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun open(offline: Boolean) {
        val nav = AppNavigationViewModel()
        nav.pushPage(AppPage.Playlists, newStack = true)
        rule.setContent {
            NavidromeClientTheme {
                HomeScreen(nav, OfflineLibrary(offline), FakePlayer())
            }
        }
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
}
