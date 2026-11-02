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
    val listTitle = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        color = AppColors.textPrimary,
    )

    val listSubtitle = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = AppColors.textSecondary,
    )

    val pageTitle = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        color = AppColors.textPrimary,
    )

    val pageTitleBig = TextStyle(
        fontSize = 32.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.textPrimary,
    )

    val fullTitle = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Medium,
        color = AppColors.textPrimary,
    )

    val fullSubtitle = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = AppColors.textSecondary,
    )

    val sectionTitle = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.textPrimary,
    )
}
