/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.Palette
import ch.vitomaiocchi.navidromeclient.ui.theme.paletteOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

private const val PlaylistCoverPixels = 1024
private const val CoverFadeMillis = 120
private const val CoverBlurSigma = 15f

@Composable
internal fun AlbumArt(
    item: MediaItem?,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    corner: Dp = 0.dp,
    contentDescription: String? = null,
    blurredBackdrop: Boolean = false,
) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(corner))) {
        val side = minOf(maxWidth, maxHeight)
        if (side <= 0.dp || side == Dp.Infinity) {
            PlaceholderArt(Modifier.fillMaxSize())
        } else {
            SizedArt(item, library, side, contentDescription, blurredBackdrop)
        }
    }
}

@Composable
private fun SizedArt(
    item: MediaItem?,
    library: MediaLibrary,
    side: Dp,
    contentDescription: String?,
    blurredBackdrop: Boolean,
) {
    if (item == null || item.coverArt.isBlank()) {
        PlaceholderArt(Modifier.fillMaxSize())
        return
    }

    val low = rememberCoverArt(library, item, AppSizes.trackAlbumArt)
        .collectAsState(CoverArt.Loading).value
    val small = side <= AppSizes.trackAlbumArt
    val high = (if (small) null else rememberCoverArt(library, item, side))
        ?.collectAsState(CoverArt.Loading)?.value

    val lowBitmap = (low as? CoverArt.Ready)?.bitmap
    val highBitmap = (high as? CoverArt.Ready)?.bitmap

    Box(Modifier.fillMaxSize()) {
        PlaceholderArt(Modifier.fillMaxSize())
        if (small || !blurredBackdrop) {
            CoverImage(highBitmap ?: lowBitmap, contentDescription, blurred = false)
        } else {
            CoverImage(lowBitmap, null, blurred = true)
            Crossfade(highBitmap, animationSpec = tween(CoverFadeMillis), label = "cover") { bitmap ->
                if (bitmap != null) CoverImage(bitmap, contentDescription, blurred = false) else Unit
            }
        }
    }
}

@Composable
private fun CoverImage(bitmap: android.graphics.Bitmap?, contentDescription: String?, blurred: Boolean) {
    if (bitmap == null) return
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = contentDescription,
        modifier = Modifier
            .fillMaxSize()
            .then(if (blurred) Modifier.blurred(CoverBlurSigma) else Modifier),
        contentScale = ContentScale.Crop,
    )
}

@Composable
internal fun PlaceholderArt(modifier: Modifier = Modifier, corner: Dp = 0.dp) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(AppColors.surface))
}

@Composable
internal fun AlbumArtBlurred(
    item: MediaItem?,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    opacity: Float = 1f,
    fade: Boolean = false,
) {
    val art = if (item != null && item.coverArt.isNotBlank()) {
        rememberCoverArt(library, item, AppSizes.trackAlbumArt).collectAsState(CoverArt.Loading).value
    } else {
        CoverArt.Missing
    }
    val bitmap = (art as? CoverArt.Ready)?.bitmap

    Box(
        modifier
            .background(AppColors.background)
            .alpha(opacity)
            .then(if (fade) Modifier.fadeToTransparent() else Modifier),
    ) {
        CoverImage(bitmap, null, blurred = true)
    }
}

@Composable
internal fun rememberAccentColor(item: MediaItem?, library: MediaLibrary): Color? {
    val palette = rememberPalette(item, library) ?: return null
    val swatch = palette.vibrant
        ?: palette.dominant
        ?: palette.lightVibrant
        ?: palette.darkVibrant
        ?: return null
    return Color(swatch)
}

@Composable
private fun rememberPalette(item: MediaItem?, library: MediaLibrary): Palette? {
    val flow = if (item == null || item.coverArt.isBlank()) {
        flowOf(CoverArt.Missing)
    } else {
        rememberCoverArt(library, item, AppSizes.trackAlbumArt)
    }
    val art = flow.collectAsState(CoverArt.Loading).value
    val bitmap = (art as? CoverArt.Ready)?.bitmap
    return remember(bitmap) {
        bitmap?.let { paletteOfPixels(it) }
    }
}

private fun paletteOfPixels(bitmap: android.graphics.Bitmap): Palette {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return paletteOf(pixels)
}

private fun Modifier.blurred(sigma: Float): Modifier = graphicsLayer {
    renderEffect = BlurEffect(sigma, sigma, TileMode.Mirror)
}

internal fun coverPixels(item: MediaItem, sizePx: Int): Int =
    if (item is Playlist) PlaylistCoverPixels else sizePx

@Composable
private fun rememberCoverArt(library: MediaLibrary, item: MediaItem, size: Dp): Flow<CoverArt> {
    val pixels = with(LocalDensity.current) { coverPixels(item, size.roundToPx()) }
    return remember(library, item, pixels) { library.coverArt(item, pixels) }
}

private fun Modifier.fadeToTransparent(): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            drawRect(
                brush = Brush.verticalGradient(listOf(Color.White, Color.Transparent)),
                blendMode = BlendMode.DstIn,
            )
        }
