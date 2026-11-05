/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.paletteOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PlaylistCoverPixels = 1024
private const val PaletteSample = 48
private const val AccentCacheEntries = 256
private const val CoverFadeMillis = 120
private const val CoverBlurSigma = 15f

internal const val RowStartDelayMillis = 100L

private const val RowStartDelayNanos = RowStartDelayMillis * 1_000_000L

internal suspend fun awaitRowStart() {
    val deadline = withFrameNanos { it } + RowStartDelayNanos
    while (withFrameNanos { it } < deadline) Unit
}

internal enum class CoverSize(val pixels: Int) {
    Thumb(128),
    Card(300),
    Full(600),
}

@Composable
internal fun AlbumArt(
    item: MediaItem?,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    corner: Dp = 0.dp,
    contentDescription: String? = null,
    blurredBackdrop: Boolean = false,
    side: Dp? = null,
    size: CoverSize = CoverSize.Thumb,
) {
    val artModifier = modifier.clip(RoundedCornerShape(corner))
    if (side != null) {
        Box(artModifier) { SizedArt(item, library, size, contentDescription, blurredBackdrop) }
        return
    }
    BoxWithConstraints(artModifier) {
        val measured = minOf(maxWidth, maxHeight)
        if (measured <= 0.dp || measured == Dp.Infinity) {
            PlaceholderArt(Modifier.fillMaxSize())
        } else {
            SizedArt(item, library, size, contentDescription, blurredBackdrop)
        }
    }
}

@Composable
private fun SizedArt(
    item: MediaItem?,
    library: MediaLibrary,
    size: CoverSize,
    contentDescription: String?,
    blurredBackdrop: Boolean,
) {
    if (item == null || item.coverArt.isBlank()) {
        PlaceholderArt(Modifier.fillMaxSize())
        return
    }

    val highBitmap = (rememberCoverState(library, item, size) as? CoverArt.Ready)?.bitmap

    if (size == CoverSize.Thumb || !blurredBackdrop) {
        Box(Modifier.fillMaxSize()) {
            PlaceholderArt(Modifier.fillMaxSize())
            CoverImage(highBitmap, contentDescription, blurred = false)
        }
        return
    }

    val lowBitmap = (rememberCoverState(library, item, CoverSize.Thumb) as? CoverArt.Ready)?.bitmap
    Box(Modifier.fillMaxSize()) {
        PlaceholderArt(Modifier.fillMaxSize())
        CoverImage(lowBitmap, null, blurred = true)
        Crossfade(highBitmap, animationSpec = tween(CoverFadeMillis), label = "cover") { bitmap ->
            if (bitmap != null) CoverImage(bitmap, contentDescription, blurred = false) else Unit
        }
    }
}

@Composable
private fun CoverImage(bitmap: android.graphics.Bitmap?, contentDescription: String?, blurred: Boolean) {
    if (bitmap == null) return
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Image(
        bitmap = image,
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
        rememberCoverState(library, item, CoverSize.Thumb)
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
    val key = item?.coverArt?.takeIf { it.isNotBlank() } ?: item?.id.orEmpty()
    var swatch by remember(key) { mutableStateOf(accentCache.get(key)) }
    if (item == null || item.coverArt.isBlank() || swatch != null) return swatch

    val art = rememberCoverState(library, item, CoverSize.Thumb)
    val bitmap = (art as? CoverArt.Ready)?.bitmap
    LaunchedEffect(key, bitmap) {
        if (bitmap == null) return@LaunchedEffect
        val color = withContext(Dispatchers.Default) { accentOf(bitmap) } ?: return@LaunchedEffect
        accentCache.put(key, color)
        swatch = color
    }
    return swatch
}

private val accentCache = LruCache<String, Color>(AccentCacheEntries)

private fun accentOf(bitmap: Bitmap): Color? {
    val sample = Bitmap.createScaledBitmap(bitmap, PaletteSample, PaletteSample, true)
    val pixels = IntArray(PaletteSample * PaletteSample)
    sample.getPixels(pixels, 0, PaletteSample, 0, 0, PaletteSample, PaletteSample)
    if (sample !== bitmap) sample.recycle()
    val palette = paletteOf(pixels)
    val swatch = palette.vibrant
        ?: palette.dominant
        ?: palette.lightVibrant
        ?: palette.darkVibrant
        ?: return null
    return Color(swatch)
}

private fun Modifier.blurred(sigma: Float): Modifier = graphicsLayer {
    renderEffect = BlurEffect(sigma, sigma, TileMode.Mirror)
}

internal fun coverPixels(item: MediaItem, sizePx: Int): Int =
    if (item is Playlist) PlaylistCoverPixels else sizePx

@Composable
private fun rememberCoverState(library: MediaLibrary, item: MediaItem, size: CoverSize): CoverArt {
    var cover by remember(library, item.coverArt, size) { mutableStateOf<CoverArt>(CoverArt.Loading) }
    LaunchedEffect(library, item.coverArt, size) {
        awaitRowStart()
        library.coverArt(item, coverPixels(item, size.pixels)).collect { cover = it }
    }
    return cover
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
