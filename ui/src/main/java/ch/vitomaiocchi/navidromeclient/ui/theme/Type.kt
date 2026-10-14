package ch.vitomaiocchi.navidromeclient.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The text styles the ui names. Same caveat as [AppColors]: the Flutter side
 * keeps them in a `theme.dart` that was not handed over, so these are Material's
 * sizes at the weights the layouts imply.
 */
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

    /** A group heading in a list of mixed hits, e.g. the "Albums" over search. */
    val sectionTitle = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.textPrimary,
    )
}
