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
    val rows = rememberQueueRows(queue)
    val listState = rememberLazyListState()

    // Each row's place in the queue, looked up by identity: the library hands the
    // same key back for the same entry the whole time it is being dragged.
    val positions = rows.associate { it.key to it.queueIndex }
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val moved = positions[from.key]
        val target = positions[to.key]
        if (moved != null && target != null) player.queueMove(moved, target)
    }

    Box(modifier.background(AppColors.background)) {
        if (rows.isEmpty()) {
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
            val current = queue ?: return@LazyColumn
            item(key = "now-playing") { SectionHeader("Now Playing") }
            rows.firstOrNull { it.current }?.let { row ->
                item(key = "current") { QueueCurrentTrackTile(row.track, imageSource) }
            }
            if (current.activeQueue.isNotEmpty()) {
                item(key = "next-up") { SectionHeader("Next Up") }
                reorderable(rows.filter { it.queued }, "queued", imageSource, reorderState, onReorderingChange)
            }
            if (current.passiveQueue.isNotEmpty()) {
                item(key = "autoplay") { SectionHeader("Autoplay", AppIcons.AllInclusive) }
                reorderable(rows.filter { !it.current && !it.queued }, "auto", imageSource, reorderState) {
                    onReorderingChange(it)
                }
            }
        }
    }
}

/** A run of rows the user may rearrange, each with the handle that starts it. */
private fun LazyListScope.reorderable(
    rows: List<QueueRow>,
    tag: String,
    imageSource: ImageSource,
    reorderState: ReorderableLazyListState,
    onReorderingChange: (Boolean) -> Unit,
) {
    items(rows, key = { "$tag-${it.key}" }) { row ->
        ReorderableItem(reorderState, key = "$tag-${row.key}") {
            QueueTrackTile(row.track, imageSource) {
                DragHandle(onReorderingChange)
            }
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
 * The grip at the end of a queued row. Holding it lifts the row and stops the
 * sheet from reading the drag as a pull towards the player.
 */
@Composable
private fun ReorderableCollectionItemScope.DragHandle(onReorderingChange: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Box(Modifier.size(HandleBox), contentAlignment = Alignment.Center) {
        Icon(
            AppIcons.DragHandle,
            contentDescription = "Reorder",
            Modifier
                .draggableHandle(
                    onDragStarted = {
                        onReorderingChange(true)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDragStopped = {
                        onReorderingChange(false)
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    },
                )
                .size(HandleIcon),
            tint = FaintInk,
        )
    }
}

// ---------- The rows ----------

/**
 * One row of the queue. [queueIndex] is its place in the part the user can
 * rearrange - the queued rows first, then the automatic ones - which is what
 * [Player.queueMove] counts, while [key] only has to be unique in the list.
 */
private data class QueueRow(
    val key: String,
    val track: Track,
    val queueIndex: Int,
    val current: Boolean,
    val queued: Boolean,
)

@Composable
private fun rememberQueueRows(queue: Queue?): List<QueueRow> {
    var rows by remember { mutableStateOf(emptyList<QueueRow>()) }
    LaunchedEffect(queue) {
        if (queue == null) {
            rows = emptyList()
            return@LaunchedEffect
        }
        val current = queue.current
        val queuedSize = queue.activeQueue.size
        val lead = if (current != null) 1 else 0
        val fetched = coroutineScope {
            (listOfNotNull(current) + queue.activeQueue + queue.passiveQueue)
                .map { async { it.fetch().first() } }
                .awaitAll()
        }

        // The same track can sit in the queue twice, so repeats need their own key.
        val seen = mutableMapOf<String, Int>()
        rows = fetched.mapIndexedNotNull { index, track ->
            if (track == null) return@mapIndexedNotNull null
            val occurrence = (seen[track.id] ?: 0) + 1
            seen[track.id] = occurrence
            QueueRow(
                key = "${track.id}#$occurrence",
                track = track,
                queueIndex = index - lead,
                current = current != null && index == 0,
                queued = index >= lead && index < lead + queuedSize,
            )
        }
    }
    return rows
}
