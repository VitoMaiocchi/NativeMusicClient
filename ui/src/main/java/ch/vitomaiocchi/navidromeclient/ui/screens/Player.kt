package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Progress
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import android.os.SystemClock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val FullCoverInset = 24.dp
private val SheetEdgeInset = 4.dp
private val TransportIcon = 56.dp
private val PlayButtonSize = 76.dp
private val PlayIcon = 56.dp
private val SeekTrackHeight = 3.dp
private val SeekThumbRadius = 6.dp
private val SeekOverlayRadius = 14.dp
private val SeekTouchHeight = 40.dp
private const val BackdropPixels = 128
private const val BackdropSigma = 15f
private const val BackdropAlpha = 0.42f
private const val BackdropScale = 1.25f

@Composable
internal fun PlayerFull(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val track by player.currentTrack.collectAsState()
    val playback by player.state.collectAsState()
    val progress by player.progress.collectAsState()
    val duration = progress.duration
    val position = remember { mutableStateOf(Duration.ZERO) }
    val playing = playback == PlayerState.PLAYING

    LaunchedEffect(progress) {
        do {
            position.value = progress.currentPosition()
            if (progress.playing) withFrameMillis { }
        } while (progress.playing)
    }

    Box(Modifier.fillMaxSize().background(AppColors.background)) {
        Backdrop(track, library)
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FullCover(
                track,
                library,
                Modifier.fillMaxWidth().padding(FullCoverInset).aspectRatio(1f),
            )
            Text(
                track?.title.orEmpty(),
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = track != null) {
                        track?.albumId?.let { albumId ->
                            nav.pushPage(AppPage.Album(albumId))
                            nav.changePlayerState(PlayerSheet.Collapsed)
                        }
                    }
                    .padding(horizontal = 16.dp),
                style = AppTextStyles.fullTitle,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                track?.artist.orEmpty(),
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = track != null) {
                        track?.artistId?.let { artistId ->
                            nav.pushPage(AppPage.Artist(artistId))
                            nav.changePlayerState(PlayerSheet.Collapsed)
                        }
                    }
                    .padding(horizontal = 16.dp),
                style = AppTextStyles.fullSubtitle,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(20.dp))
            SeekBar(
                progress = { progressOf(position.value, duration) },
                played = AppColors.primary,
                onSeek = { player.seekTo(duration * it.toDouble()) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = SheetEdgeInset),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = SheetEdgeInset)) {
                ElapsedText(position, AppTextStyles.listSubtitle, Modifier.weight(1f))
                Text(
                    formatDuration(duration),
                    style = AppTextStyles.listSubtitle,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TransportButton(AppIcons.SkipPrevious, "Previous", TransportIcon, AppColors.primary) {
                    player.previous()
                }
                Box(
                    Modifier
                        .size(PlayButtonSize)
                        .clip(CircleShape)
                        .background(AppColors.primary)
                        .clickable { if (playing) player.pause() else player.play() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playing) AppIcons.Pause else AppIcons.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        Modifier.size(PlayIcon),
                        tint = AppColors.background,
                    )
                }
                TransportButton(AppIcons.SkipNext, "Next", TransportIcon, AppColors.primary) {
                    player.next()
                }
            }
            Box(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Backdrop(item: MediaItem?, library: MediaLibrary) {
    val image = rememberImage(rememberCover(item, library, BackdropPixels)) ?: return
    val width = LocalConfiguration.current.screenWidthDp.dp * BackdropScale
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .requiredWidth(width)
                .aspectRatio(1f)
                .graphicsLayer { alpha = BackdropAlpha }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(listOf(Color.White, Color.Transparent)),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = BlurEffect(BackdropSigma, BackdropSigma, TileMode.Mirror)
                    },
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun rememberImage(art: CoverArt): ImageBitmap? {
    val bitmap = (art as? CoverArt.Ready)?.bitmap
    return remember(bitmap) { bitmap?.asImageBitmap() }
}

@Composable
private fun FullCover(track: MediaItem?, library: MediaLibrary, modifier: Modifier) {
    val pixels = with(LocalDensity.current) {
        LocalConfiguration.current.screenWidthDp.dp.roundToPx()
    }
    val art = rememberCover(track, library, pixels)
    val image = rememberImage(art)
    Box(
        modifier.clip(RoundedCornerShape(AppSizes.fullArtCorner)).background(AppColors.placeholder),
        contentAlignment = Alignment.Center,
    ) {
        when {
            image != null -> Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )

            art is CoverArt.Missing -> Icon(
                AppIcons.Album,
                contentDescription = null,
                tint = AppColors.secondary,
                modifier = Modifier.fillMaxSize(0.4f),
            )
        }
    }
}

@Composable
private fun rememberCover(item: MediaItem?, library: MediaLibrary, pixels: Int): CoverArt {
    if (item == null || item.coverArt.isBlank()) return CoverArt.Missing
    val entry = remember(item.coverArt, library, pixels) { library.coverArt(item.coverArt, pixels) }
    var art by remember(entry) { mutableStateOf(entry.peek() ?: CoverArt.Loading) }
    LaunchedEffect(entry) {
        entry.observe().collect { if (it != null) art = it }
    }
    return art
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .padding(horizontal = 36.dp, vertical = 8.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, Modifier.size(size), tint = tint)
    }
}

@Composable
private fun SeekBar(
    progress: () -> Float,
    played: Color,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val heldPosition = remember { mutableStateOf<Float?>(null) }
    val held by heldPosition
    val thumbRadius = with(LocalDensity.current) { SeekThumbRadius.toPx() }

    fun fractionAt(x: Float, width: Int): Float = seekFraction(x, width, thumbRadius)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(SeekTouchHeight)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { offset -> onSeek(fractionAt(offset.x, size.width)) })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> heldPosition.value = fractionAt(offset.x, size.width) },
                    onDragEnd = { heldPosition.value = null },
                    onDragCancel = { heldPosition.value = null },
                ) { change, _ ->
                    val fraction = fractionAt(change.position.x, size.width)
                    heldPosition.value = fraction
                    onSeek(fraction)
                }
            },
    ) {
        val shown = held ?: progress()
        val centre = size.height / 2f
        val thumb = SeekThumbRadius.toPx()
        val left = thumb
        val right = size.width - thumb
        val thumbX = left + (right - left) * shown

        drawLine(
            AppColors.progressIndicators,
            Offset(left, centre),
            Offset(right, centre),
            strokeWidth = SeekTrackHeight.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            played,
            Offset(left, centre),
            Offset(thumbX, centre),
            strokeWidth = SeekTrackHeight.toPx(),
            cap = StrokeCap.Round,
        )
        if (held != null) {
            drawCircle(AppColors.secondary.copy(alpha = 0.12f), SeekOverlayRadius.toPx(), Offset(thumbX, centre))
        }
        drawCircle(AppColors.primary, thumb, Offset(thumbX, centre))
    }
}

@Composable
private fun ElapsedText(
    position: State<Duration>,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val seconds by remember(position) { derivedStateOf { position.value.inWholeSeconds } }
    Text(formatDuration(seconds.seconds), style = style, modifier = modifier)
}

private fun Progress.currentPosition(): Duration {
    if (!playing) return position
    val now = SystemClock.elapsedRealtime().milliseconds
    val current = position + (now - measuredAt)
    return if (duration > Duration.ZERO) current.coerceAtMost(duration) else current
}

private fun progressOf(position: Duration, duration: Duration): Float =
    if (duration > Duration.ZERO) (position / duration).toFloat().coerceIn(0f, 1f) else 0f

internal fun seekFraction(x: Float, width: Int, thumbRadius: Float): Float {
    val span = width.toFloat() - 2f * thumbRadius
    if (span <= 0f) return 0f
    return ((x - thumbRadius) / span).coerceIn(0f, 1f)
}

internal fun formatDuration(duration: Duration): String {
    val totalSeconds = duration.inWholeSeconds.coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val tail = "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    return if (hours > 0) "$hours:$tail" else tail
}

@Composable
internal fun PlayerCompact(
    library: MediaLibrary,
    player: Player,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFFFF3E0)),
        contentAlignment = Alignment.Center,
    ) {
        Text("PlayerCompact")
    }
}
