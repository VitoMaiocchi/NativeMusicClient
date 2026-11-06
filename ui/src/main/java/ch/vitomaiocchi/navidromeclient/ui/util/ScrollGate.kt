/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

private val SlowScrollDpPerSecond = 1000.dp

private const val SlowScrollFrames = 2

internal class ScrollGate {

    var idle by mutableStateOf(true)
        private set

    internal fun setIdle(value: Boolean) {
        idle = value
    }

    suspend fun awaitIdle() {
        if (idle) return
        snapshotFlow { idle }.first { it }
    }
}

internal val LocalScrollGate = staticCompositionLocalOf { ScrollGate() }

@Composable
internal fun rememberScrollGate(state: LazyListState): ScrollGate =
    rememberScrollGate(
        key = state,
        inProgress = { state.isScrollInProgress },
        positionPx = {
            val first = state.layoutInfo.visibleItemsInfo.firstOrNull()
            if (first == null) 0f else first.index.toFloat() * first.size + first.offset
        },
    )

@Composable
internal fun rememberScrollGate(state: LazyGridState): ScrollGate =
    rememberScrollGate(
        key = state,
        inProgress = { state.isScrollInProgress },
        positionPx = {
            val info = state.layoutInfo.visibleItemsInfo
            val first = info.firstOrNull()
            if (first == null) {
                0f
            } else {
                val perRow = info.count { it.offset.y == first.offset.y }.coerceAtLeast(1)
                first.index.toFloat() * first.size.height / perRow + first.offset.y
            }
        },
    )

@Composable
private fun rememberScrollGate(
    key: Any,
    inProgress: () -> Boolean,
    positionPx: () -> Float,
): ScrollGate {
    val gate = remember(key) { ScrollGate() }
    val slowSpeed = with(LocalDensity.current) { SlowScrollDpPerSecond.toPx() }
    LaunchedEffect(key, slowSpeed) {
        snapshotFlow(inProgress).collectLatest { scrolling ->
            if (!scrolling) {
                gate.setIdle(true)
                return@collectLatest
            }
            var lastPosition = positionPx()
            var lastFrame = 0L
            var slow = 0
            while (true) {
                withFrameNanos { now ->
                    val position = positionPx()
                    if (lastFrame != 0L) {
                        val elapsed = (now - lastFrame).coerceAtLeast(1L)
                        val speed = abs(position - lastPosition) * 1_000_000_000f / elapsed
                        slow = if (speed <= slowSpeed) slow + 1 else 0
                        gate.setIdle(slow >= SlowScrollFrames)
                    }
                    lastPosition = position
                    lastFrame = now
                }
            }
        }
    }
    return gate
}
