package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons

/** The quiet colour of the icons that sit next to a row. */
internal val MutedInk = Color(0x8AFFFFFF)

/** The fainter one the drag handle is drawn in. */
internal val FaintInk = Color(0x61FFFFFF)

/**
 * One row of any list: art, a title, a line under it, and whatever the list
 * wants on the right. Tapping is optional, and a row with nothing to do has no
 * ripple.
 */
@Composable
internal fun ListItem(
    title: String,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    cover: CoverModel = CoverModel.None,
    artSize: Dp = AppSizes.trackAlbumArt,
    corner: Dp = AppSizes.trackArtCorner,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(cover, library, Modifier.size(artSize), corner = corner)
        Spacer(Modifier.width(8.dp))
        // The subtitle is drawn even when there is nothing to put in it: rows in
        // a list keep the same height whether or not they carry one.
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = AppTextStyles.listTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = AppTextStyles.listSubtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/**
 * A track in a list. Tapping plays it from where it sits in [onClick]; pulling
 * it to the right queues it behind what is already playing.
 */
@Composable
internal fun TrackTile(
    track: Track,
    library: MediaLibrary,
    onClick: () -> Unit,
    onSwipeToQueue: () -> Unit,
) {
    val accent = rememberAccentColor(track.cover, library) ?: AppColors.accentFallback
    SwipeableTile(onSwipe = onSwipeToQueue, color = accent) {
        ListItem(
            title = track.title,
            subtitle = track.artist,
            library = library,
            cover = track.cover,
            onClick = onClick,
        )
    }
}

/** The one row in the queue that is playing: it cannot be dragged or tapped. */
@Composable
internal fun QueueCurrentTrackTile(track: Track, library: MediaLibrary) {
    ListItem(
        title = track.title,
        subtitle = track.artist,
        library = library,
        cover = track.cover,
        trailing = { Icon(AppIcons.VolumeUp, contentDescription = null, Modifier.size(18.dp), tint = MutedInk) },
    )
}

/** A queued row: the handle at the end of it is what starts a reorder. */
@Composable
internal fun QueueTrackTile(
    track: Track,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    handle: @Composable () -> Unit,
) {
    ListItem(
        title = track.title,
        subtitle = track.artist,
        library = library,
        cover = track.cover,
        modifier = modifier,
        trailing = handle,
    )
}
