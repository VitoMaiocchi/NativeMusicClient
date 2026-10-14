package ch.vitomaiocchi.navidromeclient.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/** The ui is a dark player, so there is one scheme: no dynamic colours, no light one. */
private val AppColorScheme = darkColorScheme(
    primary = AppColors.textPrimary,
    background = AppColors.background,
    surface = AppColors.surface,
    onPrimary = AppColors.background,
    onBackground = AppColors.textPrimary,
    onSurface = AppColors.textPrimary,
)

@Composable
internal fun NavidromeClientTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColorScheme, content = content)
}
