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
private val gray = Color(0xFF6C6C6C)
private val midGray = Color(0xFF353535)
private val darkGray = Color(0xFF1E1E1E)
private val green = Color(0xFF4CAF50)
private val red = Color(0xFFE53935)

internal object AppColors {
    val background = black
    val surface = darkGray
    val surfaceBright = midGray
    val primary = white
    val secondary = lightGray
    val muted = gray
    val ripple = lightGray
    val offlineAvailable = green
    val destructive = red

    fun surfaceFrom(hsl: FloatArray): Color = tinted(hsl, 0.14f)

    fun surfaceBrightFrom(hsl: FloatArray): Color = tinted(hsl, 0.27f)

    private fun tinted(hsl: FloatArray, lightness: Float): Color {
        val saturation = if (hsl[1] < 0.15f) hsl[1] else hsl[1].coerceIn(0.55f, 0.85f)
        return Color.hsl(hsl[0], saturation, lightness)
    }
}
