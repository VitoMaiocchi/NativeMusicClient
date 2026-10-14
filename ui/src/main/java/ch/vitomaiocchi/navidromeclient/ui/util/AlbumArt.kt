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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.Palette
import ch.vitomaiocchi.navidromeclient.ui.theme.paletteOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

// ---------- What to draw ----------

/**
 * Names the art to show without holding it: the caller has a track, an album or
 * the one id the ui makes up itself ("star"), and [flow] turns that into the
 * request the image source understands.
 */
internal sealed interface CoverModel {
    val id: String

    fun flow(library: MediaLibrary, sizePx: Int): Flow<CoverArt>

    data class OfTrack(val track: Track) : CoverModel {
        override val id get() = track.coverArt
        override fun flow(library: MediaLibrary, sizePx: Int) = library.coverArt(track, sizePx)
    }

    data class OfAlbum(val album: Album) : CoverModel {
        override val id get() = album.coverArt
        override fun flow(library: MediaLibrary, sizePx: Int) = library.coverArt(album, sizePx)
    }

    data class OfArtist(val artist: Artist) : CoverModel {
        override val id get() = artist.coverArt
        override fun flow(library: MediaLibrary, sizePx: Int) = library.coverArt(artist, sizePx)
    }

    data class OfPlaylist(val playlist: Playlist) : CoverModel {
        override val id get() = playlist.coverArt
        override fun flow(library: MediaLibrary, sizePx: Int) = library.coverArt(playlist, sizePx)
    }

    /** Liked Songs. The ui draws this one itself: see [StarArt]. */
    data object Star : CoverModel {
        override val id = StarArtId
        override fun flow(library: MediaLibrary, sizePx: Int) = flowOf(CoverArt.Missing)
    }

    /** Nothing to show. */
    data object None : CoverModel {
        override val id = ""
        override fun flow(library: MediaLibrary, sizePx: Int) = flowOf(CoverArt.Missing)
    }
}

internal val Track.cover: CoverModel get() = CoverModel.OfTrack(this)
internal val Album.cover: CoverModel get() = CoverModel.OfAlbum(this)
internal val Artist.cover: CoverModel get() = CoverModel.OfArtist(this)
internal val Playlist.cover: CoverModel get() = CoverModel.OfPlaylist(this)

internal const val StarArtId = "star"

/** Cover art changing hands: blurred copy to crisp one. */
private const val CoverFadeMillis = 120

/** The blur the big sizes sit behind until the real image arrives, in pixels. */
private const val CoverBlurSigma = 15f

// ---------- Cover art ----------

/**
 * Draws [model] as large as the caller's constraints allow. Up to
 * [AppSizes.trackAlbumArt] the small image is used as it is; larger, a blurred
 * copy holds the space and the big one fades in over it.
 */
@Composable
internal fun AlbumArt(
    model: CoverModel,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    corner: Dp = 0.dp,
    contentDescription: String? = null,
) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(corner))) {
        val side = minOf(maxWidth, maxHeight)
        if (side <= 0.dp || side == Dp.Infinity) {
            PlaceholderArt(Modifier.fillMaxSize())
        } else {
            SizedArt(model, library, side, contentDescription)
        }
    }
}

@Composable
private fun SizedArt(model: CoverModel, library: MediaLibrary, side: Dp, contentDescription: String?) {
    if (model.id == StarArtId) {
        StarArt()
        return
    }
    if (model.id.isBlank()) {
        PlaceholderArt(Modifier.fillMaxSize())
        return
    }

    val low = rememberCoverArt(library, model, AppSizes.trackAlbumArt)
        .collectAsState(CoverArt.Loading).value
    val small = side <= AppSizes.trackAlbumArt
    val high = (if (small) null else rememberCoverArt(library, model, side))
        ?.collectAsState(CoverArt.Loading)?.value

    val lowBitmap = (low as? CoverArt.Ready)?.bitmap
    val highBitmap = (high as? CoverArt.Ready)?.bitmap

    Box(Modifier.fillMaxSize()) {
        // The gray placeholder sits under everything the cover will draw over it,
        // so a slot is never a hole: it shows while the art loads and stays if the
        // image never arrives.
        PlaceholderArt(Modifier.fillMaxSize())
        if (small) {
            CoverImage(lowBitmap, contentDescription, blurred = false)
        } else {
            // The blurred copy holds the space until the crisp one fades in over it.
            CoverImage(lowBitmap, null, blurred = true)
            Crossfade(highBitmap, animationSpec = tween(CoverFadeMillis), label = "cover") { bitmap ->
                if (bitmap != null) CoverImage(bitmap, contentDescription, blurred = false) else Unit
            }
        }
    }
}

/** One cover image, blurred when it stands in for a bigger one that is still coming. */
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

/**
 * The gray square that stands in for cover art that is not there yet: while the
 * image loads, while the album it belongs to is still being fetched, or when
 * there is no art at all. It keeps the slot's shape so lists and grids never
 * reflow around it.
 */
@Composable
internal fun PlaceholderArt(modifier: Modifier = Modifier, corner: Dp = 0.dp) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(AppColors.surface))
}

/**
 * Behind a page header and the expanded player: the same blurred cover, faded
 * out towards the bottom so the content below it stays readable.
 */
@Composable
internal fun AlbumArtBlurred(
    model: CoverModel,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    opacity: Float = 1f,
    fade: Boolean = false,
) {
    val art = rememberCoverArt(library, model, AppSizes.trackAlbumArt)
        .collectAsState(CoverArt.Loading).value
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

// ---------- The colours cover art lends ----------

/**
 * The loud swatch of [model]'s art, or null while there is nothing to take one
 * from: the brightest colour it has, falling back to the most common one.
 */
@Composable
internal fun rememberAccentColor(model: CoverModel?, library: MediaLibrary): Color? {
    val palette = rememberPalette(model, library) ?: return null
    val swatch = palette.vibrant
        ?: palette.dominant
        ?: palette.lightVibrant
        ?: palette.darkVibrant
        ?: return null
    return Color(swatch)
}

@Composable
private fun rememberPalette(model: CoverModel?, library: MediaLibrary): Palette? {
    val flow = if (model == null || model.id.isBlank() || model.id == StarArtId) {
        flowOf(CoverArt.Missing)
    } else {
        rememberCoverArt(library, model, AppSizes.trackAlbumArt)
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

// ---------- Pieces ----------

/**
 * Liked Songs: no art behind it, the ui paints the cover itself. The star is
 * sized off the shorter side of the cover and then placed by the layout, so it
 * is in the middle of the square whatever shape the caller gave it.
 */
@Composable
private fun StarArt() {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(StarGradientStart, StarGradientEnd))),
        contentAlignment = Alignment.Center,
    ) {
        val side = minOf(maxWidth, maxHeight)
        if (side > 0.dp && side != Dp.Infinity) {
            Icon(AppIcons.Star, contentDescription = null, Modifier.size(side * 0.6f), tint = Color.White)
        }
    }
}

private val StarGradientStart = Color(0xFF9C27B0)
private val StarGradientEnd = Color(0xFF2196F3)

// ---------- Modifiers ----------

/** A layer blur, in pixels: the same sigma the Flutter side asks ImageFilter for. */
private fun Modifier.blurred(sigma: Float): Modifier = graphicsLayer {
    renderEffect = BlurEffect(sigma, sigma, TileMode.Mirror)
}

@Composable
private fun rememberCoverArt(library: MediaLibrary, model: CoverModel, size: Dp): Flow<CoverArt> {
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    return remember(library, model, pixels) { model.flow(library, pixels) }
}

/** Fades the bottom half out, the way the header art meets the page. */
private fun Modifier.fadeToTransparent(): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(listOf(Color.White, Color.Transparent)),
            blendMode = BlendMode.DstIn,
        )
    }
