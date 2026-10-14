package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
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
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.Palette
import ch.vitomaiocchi.navidromeclient.ui.theme.paletteOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Everything drawn from cover art, plus the colours the art lends to the ui.
 *
 * [CoverModel] names the art without holding it, and the extension properties below turn
 * a track, album, artist or playlist into one; the two data objects are the covers the ui
 * makes up itself, Liked Songs (drawn by [StarArt]) and nothing.
 *
 * [AlbumArt] fills the caller's constraints: up to [AppSizes.trackAlbumArt] the small
 * image is used as it is, above it a blurred copy holds the space while the crisp one
 * fades in over it, and [PlaceholderArt] sits underneath so a slot never collapses.
 * [AlbumArtBlurred] is that same art faded out towards the bottom, for a page header or
 * the expanded player. [rememberAccentColor] takes the loudest swatch out of the art so
 * the player can tint the swipe reveal, the progress bar and the seek bar to it.
 */
internal sealed interface CoverModel {
    val id: String

    fun flow(library: MediaLibrary, sizePx: Int): Flow<CoverArt>

    data class OfTrack(val track: Track) : CoverModel {
        override val id get() = track.coverArt
        override fun flow(library: MediaLibrary, sizePx: Int) = library.coverArt(id, sizePx)
    }

    data class OfAlbum(val album: Album) : CoverModel {
        override val id get() = album.coverArt
        override fun flow(library: MediaLibrary, sizePx: Int) = library.coverArt(id, sizePx)
    }

    data class OfArtist(val artist: Artist) : CoverModel {
        override val id get() = artist.coverArt
        override fun flow(library: MediaLibrary, sizePx: Int) = library.coverArt(id, sizePx)
    }

    // A playlist cover is minted per request, so both sizes the ui asks it for must match.
    data class OfPlaylist(val playlist: Playlist) : CoverModel {
        override val id get() = playlist.coverArt
        override fun flow(library: MediaLibrary, sizePx: Int) =
            library.coverArt(id, PlaylistCoverPixels)
    }

    data object Star : CoverModel {
        override val id = StarArtId
        override fun flow(library: MediaLibrary, sizePx: Int) = flowOf(CoverArt.Missing)
    }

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

private const val PlaylistCoverPixels = 1024
private const val CoverFadeMillis = 120
private const val CoverBlurSigma = 15f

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
        PlaceholderArt(Modifier.fillMaxSize())
        if (small) {
            CoverImage(lowBitmap, contentDescription, blurred = false)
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

private fun Modifier.blurred(sigma: Float): Modifier = graphicsLayer {
    renderEffect = BlurEffect(sigma, sigma, TileMode.Mirror)
}

@Composable
private fun rememberCoverArt(library: MediaLibrary, model: CoverModel, size: Dp): Flow<CoverArt> {
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    return remember(library, model, pixels) { model.flow(library, pixels) }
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
