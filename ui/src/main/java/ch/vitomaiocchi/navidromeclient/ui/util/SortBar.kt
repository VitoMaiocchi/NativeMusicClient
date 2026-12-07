package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.background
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
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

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
internal fun SortRow(page: AppPage.SortableList) {
    val selected = page.sortType
    val scroll = rememberScrollState(page.sortScrollOffset)

    DisposableEffect(scroll) {
        onDispose { page.sortScrollOffset = scroll.value }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(start = AppSizes.l, end = AppSizes.l, bottom = AppSizes.s),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.s),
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
        style = AppTextStyles.label,
        color = if (selected) AppColors.background else AppColors.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AppColors.primary else AppColors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = AppSizes.m, vertical = AppSizes.xs),
    )
}