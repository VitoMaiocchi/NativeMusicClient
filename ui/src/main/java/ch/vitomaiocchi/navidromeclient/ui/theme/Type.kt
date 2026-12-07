/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

internal object AppTextStyles {
    val display = TextStyle(
        fontSize = 32.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.primary,
    )

    val title = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Medium,
        color = AppColors.primary,
    )

    val body = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        color = AppColors.primary,
    )

    val detail = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = AppColors.secondary,
    )

    val label = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        color = AppColors.primary,
    )

    val overline = label.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
        color = AppColors.secondary,
    )
}
