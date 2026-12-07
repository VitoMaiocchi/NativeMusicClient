package ch.vitomaiocchi.navidromeclient.ui.screens

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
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
import androidx.palette.graphics.Palette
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
import ch.vitomaiocchi.navidromeclient.ui.util.FavouriteButton
import ch.vitomaiocchi.navidromeclient.ui.util.RatingStars
import ch.vitomaiocchi.navidromeclient.ui.util.WaveformBars
import ch.vitomaiocchi.navidromeclient.ui.util.rememberWaveform
import kotlin.math.abs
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
private val ReactionPadding = PaddingValues(8.dp)
private const val LoadDelayMillis = 400L
private const val FullTickMillis = 100L
private const val MiniTickMillis = 250L
private const val SeekSettleMillis = 1_000L
private const val TintFadeMillis = 300
private const val PaletteColors = 16
private const val CachedTints = 64
private const val SeekSettleTolerance = 0.01f
private val MiniIcon = 28.dp
private const val WaveformBarFill = 0.6f
private const val WaveformBaseline = 0.7f
private const val WaveformReflectionAlpha = 0.3f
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
    val position = rememberPosition(progress, FullTickMillis)
    val scrub = remember { mutableStateOf<Float?>(null) }
    val pendingSeek = remember { mutableStateOf<Float?>(null) }
    val shownPosition = remember(duration) {
        derivedStateOf {
            (scrub.value ?: pendingSeek.value)?.let { duration * it.toDouble() } ?: position.value
        }
    }

    LaunchedEffect(pendingSeek.value) {
        if (pendingSeek.value != null) {
            delay(SeekSettleMillis)
            pendingSeek.value = null
        }
    }

    LaunchedEffect(progress) {
        val target = pendingSeek.value ?: return@LaunchedEffect
        if (abs(progressOf(progress.currentPosition(), duration) - target) < SeekSettleTolerance) {
            pendingSeek.value = null
        }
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
                progress = { pendingSeek.value ?: progressOf(position.value, duration) },
                scrub = scrub,
                onSeek = {
                    pendingSeek.value = it
                    player.seekTo(duration * it.toDouble())
                },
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
private fun rememberPosition(progress: Progress, tickMillis: Long): State<Duration> {
    val position = remember { mutableStateOf(progress.currentPosition()) }
    LaunchedEffect(progress, tickMillis) {
        position.value = progress.currentPosition()
        while (progress.playing) {
            delay(tickMillis)
            position.value = progress.currentPosition()
        }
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
    val latest = rememberLatestTrack(track, library, load)
    var starredLocally by remember(latest) { mutableStateOf<Boolean?>(null) }
    var ratedLocally by remember(latest) { mutableStateOf<Int?>(null) }
    val starred = starredLocally ?: latest?.starred ?: false
    val rating = ratedLocally ?: latest?.userRating ?: 0

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        FavouriteButton(starred, enabled = track != null, onToggle = {
            val item = track ?: return@FavouriteButton
            starredLocally = !starred
            scope.launch { runCatching { library.setStarred(item, !starred) } }
        })
        Box(Modifier.weight(1f))
        RatingStars(rating, enabled = track != null, onRate = { next ->
            val item = track ?: return@RatingStars
            ratedLocally = next
            scope.launch { runCatching { library.setRating(item, next) } }
        })
        Box(Modifier.weight(1f))
        ReactionButton(
            AppIcons.Queue,
            "Open queue",
            AppColors.primary,
            ReactionIcon,
            ReactionPadding,
            onClick = onOpenQueue,
        )
    }
}

@Composable
private fun rememberLatestTrack(track: Track?, library: MediaLibrary, load: Boolean): Track? {
    val loadable = track?.takeIf { load }
    val fresh by remember(loadable?.id, library) {
        loadable?.let { library.getTrack(it.id).flowOn(Dispatchers.Default) } ?: flowOf(null)
    }.collectAsState(null)
    return fresh?.takeIf { it.id == track?.id } ?: track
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
    val currentOnSeek by rememberUpdatedState(onSeek)
    val loudest = remember(levels) {
        levels?.filter { !it.isNaN() }?.maxOrNull()?.takeIf { it > 0f } ?: 1f
    }

    Spacer(
        modifier
            .fillMaxWidth()
            .height(WaveformHeight)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    scrub.value = fractionAt(down.position.x, size.width)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) {
                                currentOnSeek(fractionAt(change.position.x, size.width))
                                break
                            }
                            scrub.value = fractionAt(change.position.x, size.width)
                        }
                    } finally {
                        scrub.value = null
                    }
                }
            }
            .drawWithCache {
                val slot = size.width / WaveformBars
                val barWidth = slot * WaveformBarFill
                val baseline = size.height * WaveformBaseline
                val gap = 2.dp.toPx()
                val reflection = size.height - baseline - gap
                val minBar = WaveformMinBar.toPx()
                val corner = CornerRadius(barWidth / 2f)
                val bars = Path()
                val reflections = Path()
                for (bar in 0 until WaveformBars) {
                    val level = levels?.getOrNull(bar)?.takeIf { !it.isNaN() } ?: 0f
                    val height = (baseline * level / loudest).coerceAtLeast(minBar)
                    val left = bar * slot + (slot - barWidth) / 2f
                    bars.addRoundRect(RoundRect(left, baseline - height, left + barWidth, baseline, corner))
                    val mirrored = (height / baseline * reflection).coerceAtLeast(minBar)
                    reflections.addRoundRect(
                        RoundRect(left, baseline + gap, left + barWidth, baseline + gap + mirrored, corner),
                    )
                }
                val cursorWidth = WaveformCursor.toPx()

                onDrawBehind {
                    val held = scrub.value
                    val split = size.width * (held ?: progress())

                    drawPath(bars, AppColors.waveformRemaining)
                    drawPath(reflections, AppColors.waveformRemaining, alpha = WaveformReflectionAlpha)
                    clipRect(right = split) {
                        drawPath(bars, AppColors.waveformPlayed)
                        drawPath(reflections, AppColors.waveformPlayed, alpha = WaveformReflectionAlpha)
                    }

                    if (held != null) {
                        drawLine(
                            AppColors.waveformPlayed,
                            Offset(split, 0f),
                            Offset(split, size.height),
                            strokeWidth = cursorWidth,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
    )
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

private class CoverTint(val background: Color, val progress: Color)

private val coverTints = LruCache<String, CoverTint>(CachedTints)

@Composable
private fun rememberCoverTint(item: MediaItem?, art: CoverArt): CoverTint? {
    val key = item?.coverArt?.takeIf { it.isNotBlank() }
    var tint by remember(key) { mutableStateOf(key?.let { coverTints[it] }) }
    val bitmap = (art as? CoverArt.Ready)?.bitmap
    LaunchedEffect(key, bitmap) {
        if (key == null || bitmap == null || tint != null) return@LaunchedEffect
        val computed = withContext(Dispatchers.Default) {
            runCatching {
                val readable = if (bitmap.config == Bitmap.Config.HARDWARE) {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    bitmap
                }
                val palette = Palette.from(readable).maximumColorCount(PaletteColors).generate()
                if (readable !== bitmap) readable.recycle()
                val swatch = palette.vibrantSwatch
                    ?: palette.darkVibrantSwatch
                    ?: palette.lightVibrantSwatch
                    ?: palette.dominantSwatch
                    ?: return@runCatching null
                CoverTint(AppColors.miniPlayerFrom(swatch.hsl), AppColors.miniPlayerProgressFrom(swatch.hsl))
            }.getOrNull()
        } ?: return@LaunchedEffect
        coverTints.put(key, computed)
        tint = computed
    }
    return tint
}

@Composable
internal fun PlayerCompact(
    library: MediaLibrary,
    player: Player,
) {
    val track by player.currentTrack.collectAsState()
    val playback by player.state.collectAsState()
    val progress by player.progress.collectAsState()
    val position = rememberPosition(progress, MiniTickMillis)
    val scope = rememberCoroutineScope()
    val latest = rememberLatestTrack(track, library, load = true)
    var starredLocally by remember(latest) { mutableStateOf<Boolean?>(null) }
    val starred = starredLocally ?: latest?.starred ?: false
    val tint = rememberCoverTint(track, rememberCover(track, library, MiniCoverPixels))
    val background = animateColorAsState(tint?.background ?: AppColors.miniPlayer, tween(TintFadeMillis))
    val fill = animateColorAsState(tint?.progress ?: AppColors.miniPlayerProgress, tween(TintFadeMillis))

    Row(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(background.value)
                drawRect(
                    fill.value,
                    size = size.copy(width = size.width * progressOf(position.value, progress.duration)),
                )
            }
            .padding(start = AppSizes.trackRowStart, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverBox(track, library, MiniCoverPixels, AppSizes.trackArtCorner, Modifier.size(AppSizes.trackAlbumArt))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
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
        if (track != null) {
            FavouriteButton(starred, onToggle = {
                val item = latest ?: return@FavouriteButton
                starredLocally = !starred
                scope.launch { runCatching { library.setStarred(item, !starred) } }
            })
        }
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
