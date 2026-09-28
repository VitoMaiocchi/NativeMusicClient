package ch.vitomaiocchi.navidromeclient.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.vitomaiocchi.navidromeclient.ui.theme.NavidromeClientTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A drag, at the level of the gesture: which row the finger carries where, what
 * the list asks the player for, and where the playing track sits while a row is
 * held over it. The arithmetic behind a drop is covered on its own in
 * [QueueRowsTest]; this is the plumbing that reaches it.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QueueDragTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun queue(player: FakeOrderingPlayer) {
        rule.setContent {
            NavidromeClientTheme { QueueWidget(player, FakeImageSource(), Modifier.fillMaxSize()) }
        }
        rule.waitForIdle()
    }

    private fun handles() = rule.onAllNodesWithContentDescription("Reorder", useUnmergedTree = true)

    /** Walk the handle at [index] [dy] pixels, in small steps, and let go. */
    private fun drag(index: Int, dy: Float, steps: Int = 20) {
        handles()[index].performTouchInput {
            down(center)
            advanceEventTime(40)
            repeat(steps) { moveBy(Offset(0f, dy / steps)); advanceEventTime(40) }
            up()
        }
        rule.waitForIdle()
    }

    /** Walk the handle at [index] [dy] pixels and hold it there, mid-drag. */
    private fun dragAndHold(index: Int, dy: Float, steps: Int = 20) {
        handles()[index].performTouchInput {
            down(center)
            advanceEventTime(40)
            repeat(steps) { moveBy(Offset(0f, dy / steps)); advanceEventTime(40) }
        }
        rule.waitForIdle()
    }

    /** Where the row titled [title] is drawn. */
    private fun topOf(title: String): Float =
        rule.onAllNodesWithText(title, substring = true).fetchSemanticsNodes().first().boundsInRoot.top

    @Test
    fun `a row held over the playing track leaves the playing track in view`() {
        // Queued: Track 2, Track 3. Autoplay: Track 4, Track 5.
        val player = FakeOrderingPlayer((1..5).map { testTrack(it) }, active = 2)
        queue(player)

        // Track 5 is the last row; carry it up as far as the list allows and hold.
        dragAndHold(index = 3, dy = -600f)

        // The playing track is drawn below the row in the air, not under it: the
        // lifted row may cover anything but the track that is playing.
        assertTrue(
            "playing track at ${topOf("Track 1")}, dragged row at ${topOf("Track 5")}",
            topOf("Track 1") > topOf("Track 5"),
        )
    }

    @Test
    fun `a row dragged up over the playing track joins the head of the queued rows`() {
        val player = FakeOrderingPlayer((1..5).map { testTrack(it) }, active = 2)
        queue(player)

        // Track 3, the second queued row, up over Track 2 and the playing track.
        drag(index = 1, dy = -300f)

        assertEquals(listOf("track3", "track2"), player.queued)
        assertEquals(listOf("track4", "track5"), player.autoplay)
        // Nothing was said about the track that is playing, so it still is.
        assertEquals("track1", player.nowPlaying)
    }

    @Test
    fun `a row dragged down into autoplay leaves the queued rows`() {
        val player = FakeOrderingPlayer((1..5).map { testTrack(it) }, active = 2)
        queue(player)

        // Track 3, the last queued row, down past both autoplay rows.
        drag(index = 1, dy = 300f)

        assertEquals(listOf("track2"), player.queued)
        assertEquals(listOf("track4", "track5", "track3"), player.autoplay)
    }
}
