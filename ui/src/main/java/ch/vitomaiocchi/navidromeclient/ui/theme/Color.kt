package ch.vitomaiocchi.navidromeclient.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The app palette. The Flutter original keeps these in a `theme.dart` that was
 * not handed over with the rest of the ui, so the values here are read off how
 * they are used: the background behind every page and the player is black, the
 * player draws white icons on it, cover placeholders and the unfilled half of
 * the mini player are [surface], and a row being dragged lifts onto [elevated].
 */
internal object AppColors {
    /** The page, the player and the queue are all drawn on one black backdrop. */
    val background = Color(0xFF000000)

    /** Placeholder fill: cover art still loading, and the unplayed part of the mini player. */
    val surface = Color(0xFF1E1E1E)

    /** A row lifted off the list, e.g. while it is being dragged. */
    val elevated = Color(0xFF2A2A2A)

    val textPrimary = Color(0xFFFFFFFF)

    /** Second line of a row, artist and album names. */
    val textSecondary = Color(0xFFB3B3B3)

    val progressIndicators = Color(0xFF9E9E9E)

    /** Used when the cover art has no colour to lend: see [Palette]. */
    val accentFallback = Color(0xFFFF9800)
}
