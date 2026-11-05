/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

@Composable
private fun ListItem(
    title: String?,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleMark: (@Composable () -> Unit)? = null,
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
        AlbumArt(cover, library, Modifier.size(artSize), corner = corner, side = artSize)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            if (title == null) {
                PlaceholderBar(Modifier.fillMaxWidth(0.5f))
            } else {
                Text(
                    title,
                    style = AppTextStyles.listTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (subtitle == null) {
                    PlaceholderBar(Modifier.fillMaxWidth(0.3f), lineHeight = 16.dp)
                } else {
                    Text(
                        subtitle,
                        Modifier.weight(1f, fill = false),
                        style = AppTextStyles.listSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitleMark != null) {
                        Spacer(Modifier.width(4.dp))
                        subtitleMark()
                    }
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun OfflineMark() {
    Box(
        Modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(AppColors.offlineAvailable),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            AppIcons.DownloadArrow,
            contentDescription = "Available offline",
            tint = AppColors.offlineAvailableMark,
            modifier = Modifier.size(11.dp),
        )
    }
}

@Composable
private fun PlaceholderBar(modifier: Modifier = Modifier, lineHeight: Dp = 20.dp) {
    Box(modifier.height(lineHeight), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(AppColors.placeholder),
        )
    }
}

internal fun inactive(track: Track?, offline: Boolean): Boolean = offline && track != null && !track.offline

@Composable
internal fun TrackListItem(
    track: Track?,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    onClick: ((Track) -> Unit)? = null,
    onSwipeToQueue: ((Track) -> Unit)? = null,
) {
    val offline by rememberFlow(library) { library.offline() }.collectAsState(initial = false)
    val rowModifier = if (inactive(track, offline)) modifier.alpha(AppColors.inactiveAlpha) else modifier

    when {
        track == null -> ListItem(title = null, library = library, modifier = modifier, trailing = trailing)
        onSwipeToQueue == null -> TrackListItemRow(track, library, rowModifier, trailing, onClick)
        else -> SwipeableTile(
            onSwipe = { onSwipeToQueue(track) },
            modifier = rowModifier,
            color = rememberAccentColor(track, library) ?: AppColors.accentFallback,
        ) {
            TrackListItemRow(track, library, trailing = trailing, onClick = onClick)
        }
    }
}

@Composable
private fun TrackListItemRow(
    track: Track,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    onClick: ((Track) -> Unit)? = null,
) {
    ListItem(
        title = track.title,
        subtitle = track.artist,
        subtitleMark = if (track.offline) {
            { OfflineMark() }
        } else {
            null
        },
        library = library,
        modifier = modifier,
        cover = track,
        trailing = trailing,
        onClick = onClick?.let { { it(track) } },
    )
}

@Composable
internal fun QueueItem(
    track: Track?,
    library: MediaLibrary,
    current: Boolean = false,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    TrackListItem(
        track = track,
        library = library,
        modifier = modifier,
        trailing = if (current) {
            { Icon(AppIcons.VolumeUp, contentDescription = null, Modifier.size(18.dp), tint = AppColors.textMuted) }
        } else {
            trailing
        },
    )
}

@Composable
internal fun PlaylistListItem(
    playlist: Playlist?,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    onClick: ((Playlist) -> Unit)? = null,
) {
    ListItem(
        title = playlist?.name,
        subtitle = playlist?.let { "${it.songCount} songs" },
        library = library,
        modifier = modifier,
        cover = playlist,
        artSize = AppSizes.playlistAlbumArt,
        corner = AppSizes.playlistArtCorner,
        onClick = playlist?.let { loaded -> onClick?.let { action -> { action(loaded) } } },
    )
}

@Composable
internal fun ArtistListItem(
    artist: Artist?,
    library: MediaLibrary,
    modifier: Modifier = Modifier,
    onClick: ((Artist) -> Unit)? = null,
) {
    ListItem(
        title = artist?.name,
        library = library,
        modifier = modifier,
        cover = artist,
        artSize = AppSizes.artistAlbumArt,
        corner = AppSizes.artistArtCorner,
        onClick = artist?.let { loaded -> onClick?.let { action -> { action(loaded) } } },
    )
}

@Composable
internal fun AlbumListItem(
    album: Album?,
    library: MediaLibrary,
    showTitle: Boolean,
    modifier: Modifier = Modifier,
    onClick: ((Album) -> Unit)? = null,
) {
    val click = album?.let { loaded -> onClick?.let { action -> { action(loaded) } } }

    if (showTitle) {
        Column(modifier.clickable(enabled = click != null) { click?.invoke() }) {
            AlbumArt(
                album,
                library,
                Modifier.fillMaxWidth().aspectRatio(1f),
                corner = AppSizes.albumArtCorner,
                contentDescription = album?.name,
                size = CoverSize.Card,
            )
            Spacer(Modifier.height(8.dp))
            if (album == null) {
                PlaceholderBar(Modifier.fillMaxWidth(0.6f))
            } else {
                Text(
                    album.name,
                    style = AppTextStyles.listTitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        AlbumArt(
            album,
            library,
            modifier.clickable(enabled = click != null) { click?.invoke() },
            corner = AppSizes.albumArtCorner,
            contentDescription = album?.name,
            size = CoverSize.Card,
        )
    }
}
