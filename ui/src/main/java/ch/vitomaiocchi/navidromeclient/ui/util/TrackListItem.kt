package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import kotlin.time.Duration

private val HandleBox = 48.dp
private val HandleIcon = 24.dp
private val PlayingIcon = 18.dp
private val ReactionIcon = 10.dp
private val ReactionSpacing = 1.dp
private const val MaxRating = 5
private val OfflineIcon = 16.dp
private val SkeletonCorner = 4.dp
private val DurationSkeletonWidth = 32.dp
private const val SkeletonLineHeight = 0.7f
private const val TitleSkeletonWidth = 0.55f
private const val SubtitleSkeletonWidth = 0.35f

@Composable
internal fun TrackListItem(
    track: Track?,
    cover: CoverArt,
    modifier: Modifier = Modifier,
    offline: Boolean = false,
    onClick: (() -> Unit)? = null,
    onSwipe: (() -> Unit)? = null,
    dragHandle: Modifier? = null,
    playing: Boolean = false,
) {
    if (onSwipe != null && track != null) {
        SwipeableTile(onSwipe = onSwipe, modifier = modifier) {
            TrackRow(track, cover, Modifier, offline, onClick, dragHandle, playing)
        }
    } else {
        TrackRow(track, cover, modifier, offline, onClick, dragHandle, playing)
    }
}

@Composable
private fun TrackRow(
    track: Track?,
    cover: CoverArt,
    modifier: Modifier,
    offline: Boolean,
    onClick: (() -> Unit)?,
    dragHandle: Modifier?,
    playing: Boolean,
) {
    val trailingBox = dragHandle != null || playing
    val clickable = onClick != null && track != null
    Row(
        modifier
            .fillMaxWidth()
            .then(if (clickable) Modifier.clickable(onClick = onClick!!) else Modifier)
            .padding(start = 16.dp, end = if (trailingBox) 4.dp else 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackCover(if (track == null) CoverArt.Loading else cover, Modifier.size(AppSizes.trackAlbumArt))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (track == null) {
                SkeletonLine(AppTextStyles.listTitle, Modifier.fillMaxWidth(TitleSkeletonWidth))
                SkeletonLine(AppTextStyles.listSubtitle, Modifier.fillMaxWidth(SubtitleSkeletonWidth))
            } else {
                Text(track.title, style = AppTextStyles.listTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = AppTextStyles.listSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (track == null) {
            Spacer(Modifier.width(8.dp))
            SkeletonLine(AppTextStyles.listSubtitle, Modifier.width(DurationSkeletonWidth))
        } else {
            Spacer(Modifier.width(8.dp))
            if (offline) {
                Icon(
                    AppIcons.DownloadArrow,
                    contentDescription = "Available offline",
                    tint = AppColors.offlineAvailable,
                    modifier = Modifier.size(OfflineIcon),
                )
                Spacer(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(track.duration.shortLabel(), style = AppTextStyles.listSubtitle)
                if (track.starred || track.userRating > 0) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(ReactionSpacing),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (track.starred) ReactionIndicator(AppIcons.Favorite, "Favourite")
                        repeat(track.userRating.coerceIn(0, MaxRating)) {
                            ReactionIndicator(AppIcons.Star, null)
                        }
                    }
                }
            }
        }
        if (dragHandle != null) {
            Box(dragHandle.size(HandleBox), contentAlignment = Alignment.Center) {
                Icon(
                    AppIcons.DragHandle,
                    contentDescription = "Reorder",
                    tint = AppColors.secondary,
                    modifier = Modifier.size(HandleIcon),
                )
            }
        } else if (playing) {
            Box(Modifier.size(HandleBox), contentAlignment = Alignment.Center) {
                Icon(
                    AppIcons.NowPlaying,
                    contentDescription = "Now playing",
                    tint = AppColors.primary,
                    modifier = Modifier.size(PlayingIcon),
                )
            }
        }
    }
}

@Composable
private fun ReactionIndicator(icon: ImageVector, description: String?) {
    Icon(icon, contentDescription = description, tint = AppColors.secondary, modifier = Modifier.size(ReactionIcon))
}

@Composable
private fun TrackCover(cover: CoverArt, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(AppSizes.trackArtCorner)).background(AppColors.placeholder),
        contentAlignment = Alignment.Center,
    ) {
        when (cover) {
            is CoverArt.Ready -> Image(
                bitmap = remember(cover.bitmap) { cover.bitmap.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )

            CoverArt.Missing -> Icon(
                AppIcons.MusicNote,
                contentDescription = null,
                tint = AppColors.secondary,
                modifier = Modifier.fillMaxSize(0.4f),
            )

            CoverArt.Loading -> Unit
        }
    }
}

@Composable
private fun SkeletonLine(style: TextStyle, modifier: Modifier) {
    Box(contentAlignment = Alignment.CenterStart) {
        Text(" ", style = style)
        Box(
            modifier
                .height(with(LocalDensity.current) { style.fontSize.toDp() } * SkeletonLineHeight)
                .clip(RoundedCornerShape(SkeletonCorner))
                .background(AppColors.placeholder),
        )
    }
}

private fun Duration.shortLabel(): String {
    val seconds = inWholeSeconds.coerceAtLeast(0)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val rest = seconds % 60
    return if (hours > 0) "$hours:${minutes.pad()}:${rest.pad()}" else "$minutes:${rest.pad()}"
}

private fun Long.pad(): String = toString().padStart(2, '0')
