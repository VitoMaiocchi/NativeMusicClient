package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

@Composable
internal fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        maxLines = 1,
        style = AppTextStyles.detail,
        color = if (selected) AppColors.background else AppColors.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AppColors.primary else AppColors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = AppSizes.m, vertical = AppSizes.s),
    )
}