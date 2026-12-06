package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors

private val SortOrder = listOf(
    SortType.STARRED_DATE,
    SortType.TOP_RATED,
    SortType.RECENTLY_ADDED,
    SortType.RECENTLY_LISTENED,
    SortType.MOST_PLAYED,
)

private val SortType.label: String
    get() = when (this) {
        SortType.STARRED_DATE -> "Liked"
        SortType.TOP_RATED -> "Top Rated"
        SortType.RECENTLY_ADDED -> "New"
        SortType.RECENTLY_LISTENED -> "Last Played"
        SortType.MOST_PLAYED -> "Most Played"
    }

@Composable
internal fun SortRow(
    page: AppPage.SortableList,
    expanded: Float,
) {
    val selected = page.sortType
    val scroll = rememberScrollState(page.sortScrollOffset)

    DisposableEffect(scroll) {
        onDispose { page.sortScrollOffset = scroll.value }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .horizontalScroll(scroll)
            .padding(horizontal = 16.dp)
            .graphicsLayer { alpha = expanded },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SortOrder.forEach { type ->
            SortChip(
                label = type.label,
                selected = type == selected,
                onClick = { page.sortType = type },
            )
        }
    }
}
@Composable
private fun SortChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        maxLines = 1,
        fontSize = 14.sp,
        color = if (selected) AppColors.background else AppColors.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AppColors.primary else AppColors.background)
            .border(1.dp, AppColors.primary, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}