/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.theme

import androidx.compose.ui.graphics.Color

private val black = Color(0xFF000000)
private val white = Color(0xFFFFFFFF)
private val lightGray = Color(0xFFBBBBBB)
private val darkGray = Color(0xFF1E1E1E)
private val midGray = Color(0xFF353535)
private val gray = Color(0xFF6C6C6C)
private val green = Color(0xFF4CAF50)


internal object AppColors {
    val background = black
    val primary = white
    val secondary = lightGray
    val ripple = lightGray
    val placeholder = darkGray
    val progressIndicators = gray
    val offlineAvailable = green
    val swipeAction = white
    val swipeIcon = black
    val control = darkGray
    val miniPlayer = darkGray
    val miniPlayerProgress = midGray
    val waveformRemaining = gray
    val waveformPlayed = white

    fun miniPlayerFrom(hsl: FloatArray): Color =
        Color.hsl(hsl[0], tintSaturation(hsl[1]), 0.14f)

    fun miniPlayerProgressFrom(hsl: FloatArray): Color =
        Color.hsl(hsl[0], tintSaturation(hsl[1]), 0.27f)

    private fun tintSaturation(saturation: Float): Float =
        if (saturation < 0.15f) saturation else saturation.coerceIn(0.55f, 0.85f)
}
