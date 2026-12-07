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
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val s: Dp = 8.dp
    val m: Dp = 12.dp
    val l: Dp = 16.dp
    val xl: Dp = 24.dp

    val indicator: Dp = 10.dp
    val control: Dp = 40.dp
    val item: Dp = 48.dp
    val bar: Dp = 56.dp
    val headerArt: Dp = 220.dp

    const val FADED: Float = 0.4f
    const val PROMINENT: Float = 0.7f

    const val NAVIGATION_HIDE_FACTOR: Float = 0.3F
    const val PLAYER_HIDE_FACTOR: Float = 0.1F
    const val BACKDROP_BLUR: Float = 15f
    const val BACKDROP_SCALE: Float = 1.25f
    const val ANIMATION_MILLIS: Int = 250
}
