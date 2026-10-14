package ch.vitomaiocchi.navidromeclient.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The app palette. The Flutter original keeps these in a `theme.dart` that was not
 * handed over with the rest of the ui, so the values are read off how they are used:
 * one black backdrop behind every page, the player and the queue, a grey fill for
 * cover art that is still loading and for the unplayed half of the mini player, a
 * lifted grey for a dragged row, and a warm orange when the cover art has no colour
 * to lend (see [paletteOf]).
 */
internal object AppColors {
    val background = Color(0xFF000000)
    val surface = Color(0xFF1E1E1E)
    val elevated = Color(0xFF2A2A2A)
    val textPrimary = Color(0xFFFFFFFF)
    val textSecondary = Color(0xFFB3B3B3)
    val progressIndicators = Color(0xFF9E9E9E)
    val accentFallback = Color(0xFFFF9800)
}
