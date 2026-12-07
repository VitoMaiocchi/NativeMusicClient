/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object AppSizes {
    val trackAlbumArt: Dp = 46.dp
    val trackRowStart: Dp = 12.dp
    val trackRowVertical: Dp = 4.dp
    val trackArtCorner: Dp = 6.dp

    val playlistAlbumArt: Dp = 56.dp
    val playlistArtCorner: Dp = 6.dp

    val artistAlbumArt: Dp = 48.dp
    val artistArtCorner: Dp = 24.dp

    val albumArtCorner: Dp = 8.dp
    val fullArtCorner: Dp = 12.dp

    val miniPlayerHeight: Dp = 60.dp
    val navigationHeight: Dp = 80.dp

    const val NAVIGATION_HIDE_FACTOR: Float = 0.3F
    const val PLAYER_HIDE_FACTOR: Float = 0.1F

    const val BACKDROP_BLUR: Float = 15f
}
