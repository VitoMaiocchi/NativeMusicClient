/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

@Composable
internal fun ListItem(
    title: String,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    cover: MediaItem? = null,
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

@Composable
internal fun TrackItem(
    track: Track?,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    onClick: ((Track) -> Unit)? = null,
    onSwipeToQueue: ((Track) -> Unit)? = null,
) {
    when {
        track == null -> ListItem(title = "", library = library, modifier = modifier, trailing = trailing)
        onSwipeToQueue == null -> TrackItemRow(track, library, modifier, trailing, onClick)
        else -> SwipeableTile(
            onSwipe = { onSwipeToQueue(track) },
            modifier = modifier,
            color = rememberAccentColor(track, library) ?: AppColors.accentFallback,
        ) {
            TrackItemRow(track, library, trailing = trailing, onClick = onClick)
        }
    }
}

@Composable
private fun TrackItemRow(
    track: Track,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    onClick: ((Track) -> Unit)? = null,
) {
    ListItem(
        title = track.title,
        subtitle = track.artist,
        library = library,
        modifier = modifier,
        cover = track,
        trailing = trailing,
        onClick = onClick?.let { { it(track) } },
    )
}
