package ch.vitomaiocchi.navidromeclient.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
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
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlayerState
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Progress
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.PlayerSheet
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.util.WaveformBars
import ch.vitomaiocchi.navidromeclient.ui.util.rememberWaveform
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val FullCoverInset = 24.dp
private val SheetEdgeInset = 16.dp
private val TransportIcon = 56.dp
private val PlayButtonSize = 76.dp
private val PlayIcon = 56.dp
private val LoadingStroke = 3.dp
private val WaveformHeight = 64.dp
private val WaveformMinBar = 2.dp
private val WaveformCursor = 2.dp
private val ReactionIcon = 24.dp
private val RatingIcon = 20.dp
private val ReactionPadding = PaddingValues(8.dp)
private val StarPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp)
private const val LoadDelayMillis = 400L
private val MiniCover = 44.dp
private val MiniIcon = 28.dp
private const val WaveformBarFill = 0.6f
private const val WaveformBaseline = 0.7f
private const val WaveformReflectionAlpha = 0.3f
private const val MaxRating = 5
private const val StarredLookupLimit = 50
private const val StarredLookupMillis = 5_000L
private const val BackdropPixels = 128
private const val MiniCoverPixels = 128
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
    val position = rememberPosition(progress)
    val scrub = remember { mutableStateOf<Float?>(null) }
    val shownPosition = remember(duration) {
        derivedStateOf { scrub.value?.let { duration * it.toDouble() } ?: position.value }
    }
    BackHandler(enabled = nav.playerState != PlayerSheet.Collapsed) {
        val previous = if (nav.playerState == PlayerSheet.Queue) PlayerSheet.Expanded else PlayerSheet.Collapsed
        nav.changePlayerState(previous)
    }

    val settled by produceState(false) {
        delay(LoadDelayMillis)
        value = true
    }
    val waveform = rememberWaveform(track?.id?.takeIf { settled }, track?.duration ?: Duration.ZERO) {
        library.audioSource(track ?: return@rememberWaveform AudioSource.Failed)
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
            WaveformSeekBar(
                levels = waveform,
                progress = { progressOf(position.value, duration) },
                scrub = scrub,
                onSeek = { player.seekTo(duration * it.toDouble()) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = SheetEdgeInset),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = SheetEdgeInset, vertical = 4.dp)) {
                ElapsedText(shownPosition, AppTextStyles.listSubtitle, Modifier.weight(1f))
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
                        .clickable { player.toggle(playback) },
                    contentAlignment = Alignment.Center,
                ) {
                    PlayPauseIcon(playback, AppColors.background, PlayIcon)
                    if (playback == PlayerState.BUFFERING) {
                        CircularProgressIndicator(
                            Modifier.fillMaxSize().padding(LoadingStroke),
                            color = AppColors.background,
                            strokeWidth = LoadingStroke,
                        )
                    }
                }
                TransportButton(AppIcons.SkipNext, "Next", TransportIcon, AppColors.primary) {
                    player.next()
                }
            }
            Box(Modifier.weight(1f))
            Reactions(
                track,
                library,
                settled,
                { nav.changePlayerState(PlayerSheet.Queue) },
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = SheetEdgeInset, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun rememberPosition(progress: Progress): State<Duration> {
    val position = remember { mutableStateOf(progress.currentPosition()) }
    LaunchedEffect(progress) {
        do {
            position.value = progress.currentPosition()
            if (progress.playing) withFrameMillis { }
        } while (progress.playing)
    }
    return position
}

private fun Player.toggle(state: PlayerState) {
    if (state == PlayerState.PLAYING || state == PlayerState.BUFFERING) pause() else play()
}

@Composable
private fun PlayPauseIcon(state: PlayerState, tint: Color, size: Dp) {
    val active = state == PlayerState.PLAYING || state == PlayerState.BUFFERING
    Icon(
        if (active) AppIcons.Pause else AppIcons.PlayArrow,
        contentDescription = if (active) "Pause" else "Play",
        Modifier.size(size),
        tint = tint,
    )
}

@Composable
private fun Reactions(
    track: Track?,
    library: MediaLibrary,
    load: Boolean,
    onOpenQueue: () -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val loadable = track?.takeIf { load }
    val fresh by remember(loadable?.id, library) {
        loadable?.let { library.getTrack(it.id).flowOn(Dispatchers.Default) } ?: flowOf(null)
    }.collectAsState(null)
    val starredOnServer = rememberStarred(loadable, library)
    var starredLocally by remember(track?.id) { mutableStateOf<Boolean?>(null) }
    var ratedLocally by remember(track?.id) { mutableStateOf<Int?>(null) }
    val starred = starredLocally ?: starredOnServer ?: false
    val rating = ratedLocally ?: (fresh ?: track)?.userRating ?: 0

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        ReactionButton(
            if (starred) AppIcons.Favorite else AppIcons.FavoriteBorder,
            if (starred) "Remove from favourites" else "Add to favourites",
            if (starred) AppColors.primary else AppColors.secondary,
            ReactionIcon,
            ReactionPadding,
            Modifier.alpha(if (track == null) 0.4f else 1f),
        ) {
            val item = track ?: return@ReactionButton
            starredLocally = !starred
            scope.launch { library.setStarred(item, !starred) }
        }
        Box(Modifier.weight(1f))
        Row(
            Modifier.alpha(if (track == null) 0.4f else 1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (star in 1..MaxRating) {
                val filled = star <= rating
                ReactionButton(
                    if (filled) AppIcons.Star else AppIcons.StarBorder,
                    "Rate $star",
                    if (filled) AppColors.primary else AppColors.secondary,
                    RatingIcon,
                    StarPadding,
                ) {
                    val item = track ?: return@ReactionButton
                    val next = if (star == rating) 0 else star
                    ratedLocally = next
                    scope.launch { library.setRating(item, next) }
                }
            }
        }
        Box(Modifier.weight(1f))
        ReactionButton(
            AppIcons.QueueMusic,
            "Open queue",
            AppColors.primary,
            ReactionIcon,
            ReactionPadding,
            onClick = onOpenQueue,
        )
    }
}

@Composable
private fun ReactionButton(
    icon: ImageVector,
    description: String,
    tint: Color,
    size: Dp,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, Modifier.size(size), tint = tint)
    }
}

@Composable
private fun rememberStarred(track: Track?, library: MediaLibrary): Boolean? {
    val starred by produceState<Boolean?>(null, track?.id, library) {
        value = null
        if (track == null) return@produceState
        val starredMatches = TrackList.Library(SortType.STARRED_DATE, SortOrder.DESCENDING, track.title)
        library.getList(starredMatches).flowOn(Dispatchers.Default).collectLatest { list ->
            value = withContext(Dispatchers.Default) {
                (0 until minOf(list.size, StarredLookupLimit)).any { index ->
                    withTimeoutOrNull(StarredLookupMillis) {
                        list[index].observe().first { it != null }
                    }?.id == track.id
                }
            }
        }
    }
    return starred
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
                        renderEffect = BlurEffect(AppSizes.BACKDROP_BLUR, AppSizes.BACKDROP_BLUR, TileMode.Mirror)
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
    CoverBox(track, library, pixels, AppSizes.fullArtCorner, modifier)
}

@Composable
private fun CoverBox(item: MediaItem?, library: MediaLibrary, pixels: Int, corner: Dp, modifier: Modifier) {
    val art = rememberCover(item, library, pixels)
    val image = rememberImage(art)
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(AppColors.placeholder),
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
private fun WaveformSeekBar(
    levels: FloatArray?,
    progress: () -> Float,
    scrub: MutableState<Float?>,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val loudest = remember(levels) {
        levels?.filter { !it.isNaN() }?.maxOrNull()?.takeIf { it > 0f } ?: 1f
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(WaveformHeight)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { offset -> onSeek(fractionAt(offset.x, size.width)) })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> scrub.value = fractionAt(offset.x, size.width) },
                    onDragEnd = {
                        scrub.value?.let(onSeek)
                        scrub.value = null
                    },
                    onDragCancel = { scrub.value = null },
                ) { change, _ ->
                    scrub.value = fractionAt(change.position.x, size.width)
                }
            },
    ) {
        val held = scrub.value
        val shown = held ?: progress()
        val slot = size.width / WaveformBars
        val barWidth = slot * WaveformBarFill
        val baseline = size.height * WaveformBaseline
        val gap = 2.dp.toPx()
        val reflection = size.height - baseline - gap
        val minBar = WaveformMinBar.toPx()
        val corner = CornerRadius(barWidth / 2f)

        fun bars(color: Color) {
            for (bar in 0 until WaveformBars) {
                val level = levels?.getOrNull(bar)?.takeIf { !it.isNaN() } ?: 0f
                val height = (baseline * level / loudest).coerceAtLeast(minBar)
                val left = bar * slot + (slot - barWidth) / 2f
                drawRoundRect(color, Offset(left, baseline - height), Size(barWidth, height), corner)
                drawRoundRect(
                    color.copy(alpha = color.alpha * WaveformReflectionAlpha),
                    Offset(left, baseline + gap),
                    Size(barWidth, (height / baseline * reflection).coerceAtLeast(minBar)),
                    corner,
                )
            }
        }

        bars(AppColors.waveformRemaining)
        clipRect(right = size.width * shown) { bars(AppColors.waveformPlayed) }

        if (held != null) {
            val x = size.width * held
            drawLine(
                AppColors.waveformPlayed,
                Offset(x, 0f),
                Offset(x, size.height),
                strokeWidth = WaveformCursor.toPx(),
                cap = StrokeCap.Round,
            )
        }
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

private fun fractionAt(x: Float, width: Int): Float =
    if (width <= 0) 0f else (x / width).coerceIn(0f, 1f)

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
    val track by player.currentTrack.collectAsState()
    val playback by player.state.collectAsState()
    val progress by player.progress.collectAsState()
    val position = rememberPosition(progress)

    Row(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(AppColors.miniPlayer)
                drawRect(
                    AppColors.miniPlayerProgress,
                    size = size.copy(width = size.width * progressOf(position.value, progress.duration)),
                )
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverBox(track, library, MiniCoverPixels, AppSizes.trackArtCorner, Modifier.size(MiniCover))
        Text(
            track?.title.orEmpty(),
            Modifier.weight(1f).padding(horizontal = 12.dp),
            style = AppTextStyles.listTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = { player.toggle(playback) }, enabled = track != null) {
            PlayPauseIcon(playback, AppColors.primary, MiniIcon)
            if (playback == PlayerState.BUFFERING) {
                CircularProgressIndicator(
                    Modifier.fillMaxSize().padding(4.dp),
                    color = AppColors.primary,
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}
