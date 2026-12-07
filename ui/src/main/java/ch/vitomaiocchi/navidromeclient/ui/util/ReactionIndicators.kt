package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons

private val IndicatorIcon = 10.dp
private val StarSpacing = 1.dp
private val HeartSpacing = 4.dp
private const val MaxRating = 5

@Composable
internal fun ReactionIndicators(starred: Boolean, rating: Int, modifier: Modifier = Modifier) {
    val stars = rating.coerceIn(0, MaxRating)
    if (!starred && stars == 0) return
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(StarSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (starred) {
            Icon(AppIcons.Favorite, "Favourite", Modifier.size(IndicatorIcon), tint = AppColors.secondary)
            if (stars > 0) Spacer(Modifier.width(HeartSpacing - StarSpacing))
        }
        repeat(stars) {
            Icon(AppIcons.Star, null, Modifier.size(IndicatorIcon), tint = AppColors.secondary)
        }
    }
}
