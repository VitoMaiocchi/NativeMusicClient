package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.util.ListItem
import ch.vitomaiocchi.navidromeclient.ui.util.TrackTile
import ch.vitomaiocchi.navidromeclient.ui.util.cover
import kotlinx.coroutines.delay

/** The search field's handle, so a test can type into it. */
internal const val SearchFieldTag = "search-field"

/** The results list's handle. */
internal const val SearchResultsTag = "search-results"

/**
 * How long typing settles before the query is sent. A keystroke that arrives
 * inside this window just moves the deadline, so a word costs one read, not one
 * per letter.
 */
private const val SearchDebounceMillis = 250L

/**
 * The search tab: a field pinned at the top and the grouped results below it.
 *
 * The query is the only state the page owns; the library answers it. A query is
 * sent once typing has paused, and the answer is grouped into tracks, albums,
 * artists and playlists, each under its own heading.
 */
@Composable
internal fun SearchPage(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<LazyList<SearchResult>?>(null) }

    // Re-read on every settled keystroke. A blank query drops what was shown and
    // waits for the next one; anything else is sent after the pause.
    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            results = null
            return@LaunchedEffect
        }
        delay(SearchDebounceMillis)
        library.search(trimmed).collect { results = it }
    }

    Surface(Modifier.fillMaxSize(), color = AppColors.background) {
        Column(Modifier.fillMaxSize()) {
            SearchField(
                query = query,
                onQueryChange = { query = it },
                topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
            )
            val rows = searchRows(results)
            when {
                query.isBlank() -> SearchMessage("Search your library")
                // Still waiting on the first read: hold the space, show no message.
                results == null -> Box(Modifier.fillMaxSize())
                rows.isEmpty() -> SearchMessage("No results for \"${query.trim()}\"")
                else -> SearchResults(rows, nav, library, player)
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, topInset: Dp) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = topInset + 8.dp, bottom = 8.dp)
            .testTag(SearchFieldTag),
        placeholder = { Text("Search", style = AppTextStyles.listTitle) },
        leadingIcon = {
            Icon(AppIcons.Search, contentDescription = null, tint = AppColors.textSecondary)
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(AppIcons.Close, contentDescription = "Clear", tint = AppColors.textSecondary)
                }
            }
        },
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = AppColors.textPrimary,
            unfocusedTextColor = AppColors.textPrimary,
            cursorColor = AppColors.textPrimary,
            focusedBorderColor = AppColors.textSecondary,
            unfocusedBorderColor = AppColors.surface,
            focusedContainerColor = AppColors.surface,
            unfocusedContainerColor = AppColors.surface,
            focusedPlaceholderColor = AppColors.textSecondary,
            unfocusedPlaceholderColor = AppColors.textSecondary,
        ),
    )
}

@Composable
private fun SearchResults(
    rows: List<SearchRow>,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    LazyColumn(
        Modifier.fillMaxSize().testTag(SearchResultsTag),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        items(rows.size) { i ->
            when (val row = rows[i]) {
                is SearchRow.Header -> SectionHeader(row.title)

                is SearchRow.TrackRow -> TrackTile(
                    track = row.track,
                    library = library,
                    // There is no tracklist a lone search hit belongs to, so the
                    // tap opens the album it sits on, where it can be played from.
                    onClick = { nav.pushPage(AppPage.Album(row.track.albumId)) },
                    onSwipeToQueue = { player.queueAdd(row.track) },
                )

                is SearchRow.AlbumRow -> ListItem(
                    title = row.album.name,
                    subtitle = row.album.artist,
                    library = library,
                    cover = row.album.cover,
                    onClick = { nav.pushPage(AppPage.Album(row.album.id)) },
                )

                is SearchRow.ArtistRow -> ListItem(
                    title = row.artist.name,
                    library = library,
                    cover = row.artist.cover,
                    onClick = { nav.pushPage(AppPage.Artist(row.artist.id)) },
                )

                is SearchRow.PlaylistRow -> ListItem(
                    title = row.playlist.name,
                    subtitle = "${row.playlist.songCount} songs",
                    library = library,
                    cover = row.playlist.cover,
                    onClick = { nav.pushPage(AppPage.Playlist(row.playlist.id)) },
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
        style = AppTextStyles.sectionTitle,
    )
}

/** The one line a search page shows when there is nothing to list. */
@Composable
private fun SearchMessage(message: String) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Text(message, style = AppTextStyles.listSubtitle, textAlign = TextAlign.Center)
    }
}

// ---------- Turning the answer into rows ----------

/** One line of the results list: a heading, or a hit under the heading above it. */
internal sealed interface SearchRow {
    data class Header(val title: String) : SearchRow
    data class TrackRow(val track: Track) : SearchRow
    data class AlbumRow(val album: Album) : SearchRow
    data class ArtistRow(val artist: Artist) : SearchRow
    data class PlaylistRow(val playlist: Playlist) : SearchRow
}

/**
 * Flattens the mixed list the library hands back into headings and hits, one
 * heading per kind that is present, in a fixed order. An absent kind gets no
 * heading, so a page of nothing but tracks does not announce three empty ones.
 *
 * Search answers eagerly - every row is already in hand - and is capped at a few
 * hundred, so reading the whole list here is cheap; a heading's position depends
 * on the kinds above it, which a lazy walk could not know without doing this
 * anyway.
 */
internal fun searchRows(results: LazyList<SearchResult>?): List<SearchRow> {
    if (results == null) return emptyList()

    val tracks = ArrayList<Track>()
    val albums = ArrayList<Album>()
    val artists = ArrayList<Artist>()
    val playlists = ArrayList<Playlist>()
    for (i in 0 until results.size) {
        when (val hit = results[i].peek()) {
            is SearchResult.TrackResult -> tracks += hit.track
            is SearchResult.AlbumResult -> albums += hit.album
            is SearchResult.ArtistResult -> artists += hit.artist
            is SearchResult.PlaylistResult -> playlists += hit.playlist
            null -> Unit
        }
    }

    val rows = ArrayList<SearchRow>(tracks.size + albums.size + artists.size + playlists.size + 4)
    if (tracks.isNotEmpty()) {
        rows += SearchRow.Header("Tracks")
        tracks.forEach { rows += SearchRow.TrackRow(it) }
    }
    if (albums.isNotEmpty()) {
        rows += SearchRow.Header("Albums")
        albums.forEach { rows += SearchRow.AlbumRow(it) }
    }
    if (artists.isNotEmpty()) {
        rows += SearchRow.Header("Artists")
        artists.forEach { rows += SearchRow.ArtistRow(it) }
    }
    if (playlists.isNotEmpty()) {
        rows += SearchRow.Header("Playlists")
        playlists.forEach { rows += SearchRow.PlaylistRow(it) }
    }
    return rows
}
