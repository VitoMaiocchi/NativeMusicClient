package ch.vitomaiocchi.navidromeclient.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The few sizes the ui hardcodes. [trackAlbumArt] doubles as the low resolution cover
 * size: anything drawn at or below it uses the small image as-is, anything larger puts
 * a blurred copy underneath while the big one loads.
 */
internal object AppSizes {
    val trackAlbumArt: Dp = 48.dp
    val trackArtCorner: Dp = 6.dp

    val playlistAlbumArt: Dp = 56.dp
    val playlistArtCorner: Dp = 6.dp

    val albumArtCorner: Dp = 8.dp
    val fullArtCorner: Dp = 12.dp
}
