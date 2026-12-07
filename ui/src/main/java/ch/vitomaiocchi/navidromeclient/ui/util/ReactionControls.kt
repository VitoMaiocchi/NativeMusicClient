package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons

private val HeartIcon = 24.dp
private val StarIcon = 20.dp
private val HeartPadding = PaddingValues(8.dp)
private val StarPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp)
private const val MaxRating = 5
private const val DisabledAlpha = 0.4f

@Composable
internal fun FavouriteButton(
    starred: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    ControlIcon(
        icon = if (starred) AppIcons.Favorite else AppIcons.FavoriteBorder,
        description = if (starred) "Remove from favourites" else "Add to favourites",
        tint = if (starred) AppColors.primary else AppColors.secondary,
        size = HeartIcon,
        padding = HeartPadding,
        enabled = enabled,
        modifier = modifier,
        onClick = onToggle,
    )
}

@Composable
internal fun RatingStars(
    rating: Int,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        for (star in 1..MaxRating) {
            val filled = star <= rating
            ControlIcon(
                icon = if (filled) AppIcons.Star else AppIcons.StarBorder,
                description = "Rate $star",
                tint = if (filled) AppColors.primary else AppColors.secondary,
                size = StarIcon,
                padding = StarPadding,
                enabled = enabled,
            ) {
                onRate(if (star == rating) 0 else star)
            }
        }
    }
}

@Composable
private fun ControlIcon(
    icon: ImageVector,
    description: String,
    tint: Color,
    size: Dp,
    padding: PaddingValues,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, Modifier.size(size), tint = tint)
    }
}
