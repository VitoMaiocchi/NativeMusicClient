package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import kotlin.time.Duration

@Composable
internal fun TrackListItem(
    track: Track?,
    cover: CoverArt,
    modifier: Modifier = Modifier,
    offline: Boolean = false,
    onClick: (() -> Unit)? = null,
    onSwipe: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    dragHandle: Modifier? = null,
    playing: Boolean = false,
) {
    if ((onSwipe != null || onRemove != null) && track != null) {
        SwipeableTile(onSwipe = onSwipe, modifier = modifier, onSwipeBack = onRemove) {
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
            .padding(
                start = AppSizes.m,
                end = if (trailingBox) AppSizes.xs else AppSizes.m,
                top = AppSizes.xs,
                bottom = AppSizes.xs,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(if (track == null) CoverArt.Loading else cover, AppIcons.MusicNote, Modifier.size(AppSizes.item))
        Spacer(Modifier.width(AppSizes.m))
        Column(Modifier.weight(1f)) {
            if (track == null) {
                SkeletonLine(AppTextStyles.body, Modifier.fillMaxWidth(AppSizes.PROMINENT))
                SkeletonLine(AppTextStyles.detail, Modifier.fillMaxWidth(AppSizes.FADED))
            } else {
                Text(track.title, style = AppTextStyles.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        track.artist,
                        style = AppTextStyles.detail,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (offline) {
                        Spacer(Modifier.width(AppSizes.xs))
                        Icon(
                            AppIcons.Downloaded,
                            contentDescription = "Available offline",
                            tint = AppColors.offlineAvailable,
                            modifier = Modifier.size(AppSizes.m),
                        )
                    }
                }
            }
        }
        if (track == null) {
            Spacer(Modifier.width(AppSizes.s))
            SkeletonLine(AppTextStyles.detail, Modifier.width(AppSizes.control))
        } else {
            Spacer(Modifier.width(AppSizes.s))
            Column(horizontalAlignment = Alignment.End) {
                Text(track.duration.shortLabel(), style = AppTextStyles.detail.copy(color = AppColors.primary))
                ReactionIndicators(track.starred, track.userRating, Modifier.padding(top = AppSizes.xs))
            }
        }
        if (dragHandle != null) {
            Box(dragHandle.size(AppSizes.item), contentAlignment = Alignment.Center) {
                Icon(
                    AppIcons.DragHandle,
                    contentDescription = "Reorder",
                    tint = AppColors.secondary,
                    modifier = Modifier.size(AppSizes.xl),
                )
            }
        } else if (playing) {
            Box(Modifier.size(AppSizes.item), contentAlignment = Alignment.Center) {
                Icon(
                    AppIcons.NowPlaying,
                    contentDescription = "Now playing",
                    tint = AppColors.primary,
                    modifier = Modifier.size(AppSizes.l),
                )
            }
        }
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
