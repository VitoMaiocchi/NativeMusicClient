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
import ch.vitomaiocchi.navidromeclient.ui.screens.QueueWidget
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
 * A drag at the level of the gesture: which row the finger carries where, what the list
 * asks the player for, and where the playing track sits while a row is held over it. The
 * arithmetic behind a drop is covered on its own in [QueueRowsTest]; this is the plumbing
 * that reaches it.
 */
class QueueDragTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun queue(player: FakeOrderingPlayer) {
        rule.setContent {
            NavidromeClientTheme { QueueWidget(player, FakeMediaLibrary(), Modifier.fillMaxSize()) }
        }
        rule.waitForIdle()
    }

    private fun handles() = rule.onAllNodesWithContentDescription("Reorder", useUnmergedTree = true)

    private fun drag(index: Int, dy: Float, steps: Int = 20) {
        handles()[index].performTouchInput {
            down(center)
            advanceEventTime(40)
            repeat(steps) { moveBy(Offset(0f, dy / steps)); advanceEventTime(40) }
            up()
        }
        rule.waitForIdle()
    }

    private fun dragAndHold(index: Int, dy: Float, steps: Int = 20) {
        handles()[index].performTouchInput {
            down(center)
            advanceEventTime(40)
            repeat(steps) { moveBy(Offset(0f, dy / steps)); advanceEventTime(40) }
        }
        rule.waitForIdle()
    }

    private fun topOf(title: String): Float =
        rule.onAllNodesWithText(title, substring = true).fetchSemanticsNodes().first().boundsInRoot.top

    @Test
    fun `a row held over the playing track is drawn below it`() {
        val player = FakeOrderingPlayer((1..5).map { testTrack(it) }, active = 2)
        queue(player)

        dragAndHold(index = 3, dy = -600f)

        assertTrue(
            "playing track at ${topOf("Track 1")}, dragged row at ${topOf("Track 5")}",
            topOf("Track 1") < topOf("Track 5"),
        )
    }

    @Test
    fun `a row dragged up over the playing track joins the head of the queued rows`() {
        val player = FakeOrderingPlayer((1..5).map { testTrack(it) }, active = 2)
        queue(player)

        drag(index = 1, dy = -300f)

        assertEquals(listOf("track3", "track2"), player.queued)
        assertEquals(listOf("track4", "track5"), player.autoplay)
        assertEquals("track1", player.nowPlaying)
    }

    @Test
    fun `a row dragged down into autoplay leaves the queued rows`() {
        val player = FakeOrderingPlayer((1..5).map { testTrack(it) }, active = 2)
        queue(player)

        drag(index = 1, dy = 300f)

        assertEquals(listOf("track2"), player.queued)
        assertEquals(listOf("track4", "track5", "track3"), player.autoplay)
    }

    @Test
    fun `a row added after a drag joins the queued rows the drag left`() {
        val player = FakeOrderingPlayer((1..5).map { testTrack(it) }, active = 2)
        queue(player)

        drag(index = 1, dy = 300f)
        player.queueAdd(testTrack(99))
        rule.waitForIdle()

        assertEquals(listOf("track2", "track99"), player.queued)
        assertEquals(listOf("track4", "track5", "track3"), player.autoplay)
    }

    @Test
    fun `an added row is drawn among the queued rows`() {
        val player = FakeOrderingPlayer((1..5).map { testTrack(it) }, active = 2)
        queue(player)

        player.queueAdd(testTrack(99))
        rule.waitForIdle()

        assertTrue(
            "added row at ${topOf("Track 99")}, autoplay row at ${topOf("Track 4")}",
            topOf("Track 99") < topOf("Track 4"),
        )
    }
}
