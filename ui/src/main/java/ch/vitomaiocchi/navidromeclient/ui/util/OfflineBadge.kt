package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes

@Composable
internal fun OfflineBadge(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(AppColors.offlineAvailable),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            AppIcons.ArrowDownward,
            contentDescription = "Available offline",
            tint = AppColors.background,
            modifier = Modifier.fillMaxSize(AppSizes.PROMINENT),
        )
    }
}
