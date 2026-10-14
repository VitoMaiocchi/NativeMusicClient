package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumArt
import ch.vitomaiocchi.navidromeclient.ui.util.AlbumArtBlurred
import ch.vitomaiocchi.navidromeclient.ui.util.CoverModel
import ch.vitomaiocchi.navidromeclient.ui.util.cover
import ch.vitomaiocchi.navidromeclient.ui.util.rememberAccentColor
import kotlin.time.Duration

/**
 * The player, in one piece: the mini row on top of the navigation bar and the
 * full screen sheet it grows into. [factor] runs 0..1 over that growth, and past
 * the first tenth of it the mini row has crossfaded away and the sheet has
 * taken its place, whatever height it currently has.
 */
@Composable
internal fun PlayerWidget(
    player: Player,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    miniHeight: Dp,
    fullHeight: Dp,
    factor: () -> Float,
    showMini: Boolean,
    showFull: Boolean,
    modifier: Modifier = Modifier,
) {
    val track by player.currentTrack.collectAsState(initial = null)
    val playback by player.state.collectAsState(initial = PlayerState.STOPPED)
    val position by player.position.collectAsState(initial = Duration.ZERO)
    val duration by player.duration.collectAsState(initial = Duration.ZERO)
    val playing = playback == PlayerState.PLAYING

    val cover = track?.cover
    val accent = rememberAccentColor(cover, library)
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val expand = { (factor() / ExpandFade).coerceIn(0f, 1f) }

    Box(modifier.fillMaxWidth().background(AppColors.background).clipToBounds()) {
        // Laid out at its full size and revealed by the height of the box around
        // it, so nothing inside reflows while the sheet is being dragged. The
        // background is what the page would otherwise show through: it stays put
        // while the row and the sheet cross over each other.
        //
        // wrapContentHeight(Alignment.Top, unbounded) is what anchors this full
        // height to the top of the box around it, the way Flutter's OverflowBox
        // does; without it the taller content is centred in the shorter box and
        // the mini row is pushed off the top of the screen, invisible.
        Box(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .requiredHeight(fullHeight),
        ) {
            // Whichever half is not being drawn is not there at all: at full size
            // an invisible row would still take taps off the top of the sheet.
            if (showFull) ExpandedPlayer(
                track = track,
                library = library,
                playing = playing,
                position = position,
                duration = duration,
                accent = accent,
                topInset = topInset,
                alpha = expand,
                onPlayPause = { if (playing) player.pause() else player.play() },
                onSkipPrevious = { player.previous() },
                onSkipNext = { player.next() },
                onSeek = { fraction ->
                    player.seekTo(duration * fraction.toDouble())
                },
                onOpenAlbum = track?.albumId?.let { albumId ->
                    {
                        nav.pushPage(AppPage.Album(albumId))
                        nav.changePlayerState(PlayerSheet.Collapsed)
                    }
                },
                onOpenArtist = track?.artistId?.let { artistId ->
                    {
                        nav.pushPage(AppPage.Artist(artistId))
                        nav.changePlayerState(PlayerSheet.Collapsed)
                    }
                },
            )
            if (showMini) MiniPlayer(
                track = track,
                library = library,
                playing = playing,
                progress = progressOf(position, duration),
                accent = accent,
                height = miniHeight,
                alpha = { 1f - expand() },
                onPlayPause = { if (playing) player.pause() else player.play() },
            )
        }
    }
}

/** How far the sheet has to come up before the mini row is gone. */
internal const val ExpandFade = 0.1f

private val MiniCoverInset = 8.dp
private val MiniCoverSize = AppSizes.trackAlbumArt
private val MiniPlayIcon = 32.dp
private val MiniButton = 48.dp

private val FullCoverInset = 24.dp

/** How far the seek bar and the times under it sit from the sides of the sheet. */
private val SheetEdgeInset = 4.dp
private val TransportIcon = 56.dp
private val PlayButtonSize = 76.dp
private val PlayIcon = 56.dp

private val SeekTrackHeight = 3.dp
private val SeekThumbRadius = 6.dp
private val SeekOverlayRadius = 14.dp
private val SeekTouchHeight = 40.dp

/** The mini row: cover, what is playing, a play button, over a progress bar. */
@Composable
private fun MiniPlayer(
    track: Track?,
    library: MediaLibrary,
    playing: Boolean,
    progress: Float,
    accent: Color?,
    height: Dp,
    alpha: () -> Float,
    onPlayPause: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { this.alpha = alpha() },
    ) {
        // The bar is the row's whole background: the unplayed part in the surface
        // colour, the played part in the track's own, drawn over the top of it rather
        // than beside it. Beside it, the second fill is sized against what the first
        // left behind and comes out short of the end of the row.
        Box(Modifier.fillMaxSize().background(AppColors.surface))
        Box(
            Modifier
                .fillMaxWidth(progress)
                .fillMaxHeight()
                .background(accent ?: AppColors.progressIndicators),
        )
        Row(
            Modifier.fillMaxSize().padding(horizontal = MiniCoverInset, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArt(
                track?.cover ?: CoverModel.None,
                library,
                Modifier.size(MiniCoverSize),
                corner = AppSizes.trackArtCorner,
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track?.title.orEmpty(),
                    style = AppTextStyles.listTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track?.artist.orEmpty(),
                    style = AppTextStyles.listSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onPlayPause, modifier = Modifier.size(MiniButton)) {
                Icon(
                    if (playing) AppIcons.Pause else AppIcons.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    Modifier.size(MiniPlayIcon),
                    tint = AppColors.textPrimary,
                )
            }
        }
    }
}

/** The sheet: the cover the track plays under, then what to do with it. */
@Composable
private fun ExpandedPlayer(
    track: Track?,
    library: MediaLibrary,
    playing: Boolean,
    position: Duration,
    duration: Duration,
    accent: Color?,
    topInset: Dp,
    alpha: () -> Float,
    onPlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenAlbum: (() -> Unit)?,
    onOpenArtist: (() -> Unit)?,
) {
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
        // The cover itself, blown up past the edges and softened, behind everything.
        // It sits outside the column below, so it starts at the very top of the sheet:
        // the strip under the status bar is the art, the way it is in the Flutter
        // original, rather than a black band with the art beginning beneath it.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val backdrop = maxWidth * 1.25f
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                AlbumArtBlurred(
                    track?.cover ?: CoverModel.None,
                    library,
                    Modifier.requiredWidth(backdrop).aspectRatio(1f),
                    opacity = 0.42f,
                    fade = true,
                )
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = topInset),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                AlbumArt(
                    track?.cover ?: CoverModel.None,
                    library,
                    Modifier.fillMaxWidth().padding(FullCoverInset).aspectRatio(1f),
                    corner = AppSizes.fullArtCorner,
                    contentDescription = track?.title,
                )
            }
            Text(
                track?.title.orEmpty(),
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = onOpenAlbum != null) { onOpenAlbum?.invoke() }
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
                    .clickable(enabled = onOpenArtist != null) { onOpenArtist?.invoke() }
                    .padding(horizontal = 16.dp),
                style = AppTextStyles.fullSubtitle,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(20.dp))
            SeekBar(
                progress = progressOf(position, duration),
                played = accent ?: AppColors.textPrimary,
                onSeek = onSeek,
                modifier = Modifier.fillMaxWidth().padding(horizontal = SheetEdgeInset),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = SheetEdgeInset)) {
                Text(formatDuration(position), style = AppTextStyles.listSubtitle, modifier = Modifier.weight(1f))
                Text(
                    formatDuration(duration),
                    style = AppTextStyles.listSubtitle,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TransportButton(AppIcons.SkipPrevious, "Previous", TransportIcon, AppColors.textPrimary, onSkipPrevious)
                Box(
                    Modifier
                        .size(PlayButtonSize)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(onClick = onPlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playing) AppIcons.Pause else AppIcons.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        Modifier.size(PlayIcon),
                        tint = Color.Black,
                    )
                }
                TransportButton(AppIcons.SkipNext, "Next", TransportIcon, AppColors.textPrimary, onSkipNext)
            }
            Box(Modifier.weight(1f))
        }
    }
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

/**
 * The seek bar, drawn rather than themed: a thin track, a round thumb and the
 * quiet circle under it while it is being held. Tapping anywhere on the track
 * seeks there too.
 */
@Composable
private fun SeekBar(
    progress: Float,
    played: Color,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var held by remember { mutableStateOf<Float?>(null) }
    val shown = held ?: progress

    fun fractionAt(x: Float, width: Int): Float {
        val radius = SeekThumbRadius.value / 2f
        val span = width.toFloat() - 2f * radius
        if (span <= 0f) return 0f
        return ((x - radius) / span).coerceIn(0f, 1f)
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(SeekTouchHeight)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { offset -> onSeek(fractionAt(offset.x, size.width)) })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> held = fractionAt(offset.x, size.width) },
                    onDragEnd = { held = null },
                    onDragCancel = { held = null },
                ) { change, _ ->
                    val fraction = fractionAt(change.position.x, size.width)
                    held = fraction
                    onSeek(fraction)
                }
            },
    ) {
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
            drawCircle(AppColors.textPrimary.copy(alpha = 0.12f), SeekOverlayRadius.toPx(), Offset(thumbX, centre))
        }
        drawCircle(AppColors.textPrimary, thumb, Offset(thumbX, centre))
    }
}

private fun progressOf(position: Duration, duration: Duration): Float =
    if (duration > Duration.ZERO) (position / duration).toFloat().coerceIn(0f, 1f) else 0f

/** mm:ss, the way the position and the length of a track are labelled. */
private fun formatDuration(duration: Duration): String {
    val minutes = duration.inWholeMinutes % 60
    val seconds = duration.inWholeSeconds % 60
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
}
