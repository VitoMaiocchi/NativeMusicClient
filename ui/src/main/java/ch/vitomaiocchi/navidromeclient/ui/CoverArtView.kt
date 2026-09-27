package ch.vitomaiocchi.navidromeclient.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

// ---------- Requests ----------

/**
 * Cover art is asked for at a pixel size and never built by the ui, so this is
 * the one place the requests come from. Remembered because the sources hand back
 * a fresh flow per call, and re-collecting on every recomposition would restart
 * the load.
 */
@Composable
internal fun rememberCoverArt(imageSource: ImageSource, track: Track, size: Dp): Flow<CoverArt> =
    rememberFlowAtSize(imageSource, track, size) { imageSource.coverArt(track, it) }

@Composable
internal fun rememberCoverArt(imageSource: ImageSource, album: Album, size: Dp): Flow<CoverArt> =
    rememberFlowAtSize(imageSource, album, size) { imageSource.coverArt(album, it) }

@Composable
internal fun rememberCoverArt(imageSource: ImageSource, artist: Artist, size: Dp): Flow<CoverArt> =
    rememberFlowAtSize(imageSource, artist, size) { imageSource.coverArt(artist, it) }

@Composable
internal fun rememberCoverArt(imageSource: ImageSource, playlist: Playlist, size: Dp): Flow<CoverArt> =
    rememberFlowAtSize(imageSource, playlist, size) { imageSource.coverArt(playlist, it) }

@Composable
private fun <T> rememberFlowAtSize(
    imageSource: ImageSource,
    model: T,
    size: Dp,
    request: (Int) -> Flow<CoverArt>,
): Flow<CoverArt> {
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    return remember(imageSource, model, pixels) { request(pixels) }
}

// ---------- Rendering ----------

private val CoverPlaceholder = Color(0xFFE8DFC8)
private val CoverPlaceholderInk = Color(0xFF6B6558)

/**
 * Renders whatever [rememberCoverArt] asked for, in a box the caller sizes. A
 * null request - nothing to show yet - leaves the placeholder in place.
 */
@Composable
internal fun CoverArtView(
    art: Flow<CoverArt>?,
    modifier: Modifier = Modifier,
    corner: Dp = 6.dp,
    contentDescription: String? = null,
) {
    val nothing = remember { flowOf(CoverArt.Missing) }
    val cover by (art ?: nothing).collectAsState(initial = CoverArt.Loading)
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(CoverPlaceholder),
        contentAlignment = Alignment.Center,
    ) {
        when (val resolved = cover) {
            is CoverArt.Ready -> Image(
                bitmap = resolved.bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )

            CoverArt.Loading -> CircularProgressIndicator(
                Modifier.fillMaxSize(0.25f),
                strokeWidth = 2.dp,
                color = CoverPlaceholderInk,
            )

            CoverArt.Missing -> Text(
                "?",
                color = CoverPlaceholderInk,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}
