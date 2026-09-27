package ch.vitomaiocchi.navidromeclient.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.Queue
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.TrackListItem
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

/** Section headings: small, spaced out and quiet. */
private val SectionHeading = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.2.sp,
    color = Color(0x8AFFFFFF),
)

private val SectionIcon = 13.dp

/** The width the drag handle sits in, so it does not shift the row's text. */
private val HandleBox = 40.dp
private val HandleIcon = 24.dp

// Headings carry their own keys so a row can never take a heading's place.
private const val NowPlayingHeading = "h-now-playing"
private const val NextUpHeading = "h-next-up"
private const val AutoplayHeading = "h-autoplay"

/**
 * The queue, as one list with three headings in it: the track that is playing,
 * then the rows the user queued behind it, then what will follow on its own. Only
 * the queued rows can be dragged, and they carry a handle that says so.
 */
@Composable
internal fun QueueWidget(
    player: Player,
    imageSource: ImageSource,
    modifier: Modifier = Modifier,
    onReorderingChange: (Boolean) -> Unit = {},
) {
    val queue by player.queue.collectAsState(initial = null)
    val rows = remember { QueueRows() }
    var reordering by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        // The drop has already been drawn: tell the player the same move it shows.
        rows.move(from.key, to.key)?.let { player.queueMove(it.from, it.to) }
    }

    // Whether a drag is in the air, as the list itself sees it. The row being
    // dragged is not asked: it can scroll out of the list and never report back.
    val dragging = reorderState.isAnyItemDragging
    LaunchedEffect(dragging) {
        reordering = dragging
        onReorderingChange(dragging)
    }

    // While a row is being dragged the list is ahead of the player, so the player
    // is left alone until the row is down and the two can be put back in step.
    LaunchedEffect(queue, reordering) {
        if (!reordering) rows.sync(queue)
    }

    Box(modifier.background(AppColors.background)) {
        val drawn = rows.rows
        if (queue != null && drawn.isEmpty()) {
            Text(
                "Queue is empty",
                Modifier.align(Alignment.Center),
                style = TextStyle(color = AppColors.textSecondary),
            )
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            // Clear of the status bar, which the sheet slides up underneath.
            contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()),
        ) {
            item(key = NowPlayingHeading) { SectionHeader("Now Playing") }
            drawn.firstOrNull()?.takeIf { it.current }?.let { row ->
                item(key = row.key) { QueueCurrentTrackTile(row.track, imageSource) }
            }

            val queued = drawn.drop(rows.lead).take(rows.activeSize)
            if (queued.isNotEmpty()) {
                item(key = NextUpHeading) { SectionHeader("Next Up") }
                reorderable(queued, imageSource, reorderState)
            }

            val autoplay = drawn.drop(rows.lead + rows.activeSize)
            if (autoplay.isNotEmpty()) {
                item(key = AutoplayHeading) { SectionHeader("Autoplay", AppIcons.AllInclusive) }
                reorderable(autoplay, imageSource, reorderState)
            }
        }
    }
}

/** A run of rows the user may rearrange, each with the handle that starts it. */
private fun LazyListScope.reorderable(
    rows: List<QueueRow>,
    imageSource: ImageSource,
    reorderState: ReorderableLazyListState,
) {
    // The key of the row and the key the list is built with have to be the same
    // one: it is how a drag finds the row it is moving.
    items(rows, key = { it.key }) { row ->
        ReorderableItem(reorderState, key = row.key) {
            QueueTrackTile(row.track, imageSource) { DragHandle() }
        }
    }
}

@Composable
private fun SectionHeader(title: String, icon: ImageVector? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title.uppercase(), style = SectionHeading)
        if (icon != null) {
            Spacer(Modifier.size(6.dp))
            Icon(icon, contentDescription = null, Modifier.size(SectionIcon), tint = FaintInk)
        }
    }
}

/**
 * The grip at the end of a queued row. Holding it lifts the row, and the sheet
 * is told a drag is in the air - which is what keeps it from reading the gesture
 * as a pull towards the player.
 */
@Composable
private fun ReorderableCollectionItemScope.DragHandle() {
    val haptics = LocalHapticFeedback.current
    Box(Modifier.size(HandleBox), contentAlignment = Alignment.Center) {
        Icon(
            AppIcons.DragHandle,
            contentDescription = "Reorder",
            Modifier
                .draggableHandle(
                    onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onDragStopped = { haptics.performHapticFeedback(HapticFeedbackType.ContextClick) },
                )
                .size(HandleIcon),
            tint = FaintInk,
        )
    }
}

// ---------- The rows ----------

/** One row of the queue: what to draw, and where it sits among its own. */
internal data class QueueRow(val key: String, val track: Track, val current: Boolean)

/** One drop, in the indices [Player.queueMove] counts in. */
internal data class QueueMove(val from: Int, val to: Int)

/**
 * The rows the queue draws, in the order it draws them. The player's queue is
 * the input, and a row the user drops is moved here and told to the player in
 * the same breath: the list never has to wait for the player to come back round
 * before it shows the drop, which is the difference between smooth and stutter.
 */
internal class QueueRows {

    private val drawn = mutableStateListOf<QueueRow>()

    /** The rows, current track first. */
    val rows: List<QueueRow> get() = drawn

    /** How many rows at the head of the queue the user queued themselves. */
    var activeSize by mutableStateOf(0)
        private set

    /** Rows the current track occupies at the head of the list: one while something is playing. */
    val lead: Int get() = if (drawn.firstOrNull()?.current == true) 1 else 0

    /** What each queue entry turned out to be, so it is only fetched once. */
    private val fetched = HashMap<TrackListItem, Track>()

    /**
     * Puts [fromKey] where [toKey] is, the same move [Player.queueMove] is asked
     * for, and hands back the pair of queue indices to tell it about.
     */
    fun move(fromKey: Any?, toKey: Any?): QueueMove? {
        val from = drawn.indexOfFirst { it.key == fromKey }
        val to = drawn.indexOfFirst { it.key == toKey }
        if (from < 0 || to < 0 || from == to) return null

        drawn.add(to, drawn.removeAt(from))
        val fromQueue = from - lead
        val toQueue = to - lead
        activeSize = pinned(fromQueue, toQueue, activeSize)
        return QueueMove(fromQueue, toQueue)
    }

    /** Reads the player's queue in: the rows, their order and where the split sits. */
    suspend fun sync(queue: Queue?) {
        if (queue == null) {
            drawn.clear()
            activeSize = 0
            return
        }

        val entries = listOfNotNull(queue.current) + queue.activeQueue + queue.passiveQueue
        val tracks = coroutineScope {
            entries.map { entry -> async { known(entry) } }.awaitAll()
        }

        // The same track can sit in the queue twice, so repeats need their own key.
        val seen = mutableMapOf<String, Int>()
        val incoming = tracks.mapIndexedNotNull { index, track ->
            if (track == null) return@mapIndexedNotNull null
            val occurrence = (seen[track.id] ?: 0) + 1
            seen[track.id] = occurrence
            QueueRow(key = "${track.id}#$occurrence", track = track, current = index == 0 && queue.current != null)
        }

        if (drawn.toList() != incoming) {
            drawn.clear()
            drawn.addAll(incoming)
        }
        activeSize = queue.activeQueue.size
    }

    private suspend fun known(entry: TrackListItem): Track? =
        fetched[entry] ?: entry.fetch().first()?.also { fetched[entry] = it }
}

/**
 * Whether the split between queued and autoplay rows shifts when one is dragged
 * over it: the player counts the queued rows, so a row crossing the split takes
 * one with it. The player is the one that decides this; the queue mirrors it so
 * the headings stay where the row is while the drag is still in the air.
 */
private fun pinned(from: Int, to: Int, activeSize: Int): Int = when {
    from < activeSize && to >= activeSize -> activeSize - 1
    from >= activeSize && to < activeSize -> activeSize + 1
    else -> activeSize
}
