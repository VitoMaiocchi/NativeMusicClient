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
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes

private const val MaxRating = 5

@Composable
internal fun ReactionIndicators(starred: Boolean, rating: Int, modifier: Modifier = Modifier) {
    val stars = rating.coerceIn(0, MaxRating)
    if (!starred && stars == 0) return
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (starred) {
            Icon(AppIcons.Favorite, "Favourite", Modifier.size(AppSizes.indicator), tint = AppColors.secondary)
            if (stars > 0) Spacer(Modifier.width(AppSizes.xxs))
        }
        repeat(stars) {
            Icon(AppIcons.Star, null, Modifier.size(AppSizes.indicator), tint = AppColors.secondary)
        }
    }
}
