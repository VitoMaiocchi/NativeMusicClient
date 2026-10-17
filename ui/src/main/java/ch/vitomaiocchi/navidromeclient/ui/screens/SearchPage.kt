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
import androidx.compose.runtime.collectAsState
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
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.util.CoverModel
import ch.vitomaiocchi.navidromeclient.ui.util.ListItem
import ch.vitomaiocchi.navidromeclient.ui.util.TrackTile
import ch.vitomaiocchi.navidromeclient.ui.util.cover
import kotlinx.coroutines.delay

/**
 * The search tab: a field pinned at the top and the grouped results below it. The query is
 * the only state the page owns and the library answers it, a keystroke only moving the
 * deadline so a word costs one read rather than one per letter, and a blank query dropping
 * what was shown.
 *
 * A search is a query on three typed lists, so the page reads a track list, an album list and
 * an artist list and flattens the three answers into [SearchRow]s, one heading per kind that
 * has hits, in a fixed order, so a page of nothing but tracks does not announce three empty
 * headings. Like every other list each read is answered from the disk first and revalidated
 * against the wire, so the rows are handles the page reads as it draws them. A lone track hit
 * has no tracklist to play from, so tapping it opens the album it sits on. [SearchFieldTag]
 * and [SearchResultsTag] are the handles the tests type into and read.
 */
internal const val SearchFieldTag = "search-field"

internal const val SearchResultsTag = "search-results"

private const val SearchDebounceMillis = 250L

private val SearchSortType = SortType.RECENTLY_ADDED

private val SearchSortOrder = SortOrder.DESCENDING

@Composable
internal fun SearchPage(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    var query by rememberSaveable { mutableStateOf("") }
    // The debounced query, and the word the three lists below are named after. It stays
    // blank until the typed word has settled, which is what keeps a blank answer showing
    // before the first read.
    var searched by remember { mutableStateOf("") }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searched = ""
            return@LaunchedEffect
        }
        delay(SearchDebounceMillis)
        searched = trimmed
    }

    Surface(Modifier.fillMaxSize(), color = AppColors.background) {
        Column(Modifier.fillMaxSize()) {
            SearchField(
                query = query,
                onQueryChange = { query = it },
                topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
            )
            when {
                query.isBlank() -> SearchMessage("Search your library")
                searched.isEmpty() -> Box(Modifier.fillMaxSize())
                else -> {
                    val trackList = remember(searched) {
                        TrackList.Library(SearchSortType, SearchSortOrder, searched)
                    }
                    val albumList = remember(searched) {
                        AlbumList.Library(SearchSortType, SearchSortOrder, searched)
                    }
                    val artistList = remember(searched) {
                        ArtistList.Library(SearchSortType, SearchSortOrder, searched)
                    }
                    val tracks by rememberFlow(library, trackList) { library.getList(trackList) }
                        .collectAsState(initial = null)
                    val albums by rememberFlow(library, albumList) { library.getList(albumList) }
                        .collectAsState(initial = null)
                    val artists by rememberFlow(library, artistList) { library.getList(artistList) }
                        .collectAsState(initial = null)

                    val rows = searchRows(tracks, albums, artists)
                    when {
                        tracks == null || albums == null || artists == null -> Box(Modifier.fillMaxSize())
                        rows.isEmpty() -> SearchMessage("No results for \"$searched\"")
                        else -> SearchResults(rows, nav, library, player)
                    }
                }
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

                is SearchRow.TrackRow -> {
                    val track = rememberEntryValue(row.track)
                    if (track == null) {
                        ListItem(title = "", library = library)
                    } else {
                        TrackTile(
                            track = track,
                            library = library,
                            onClick = { nav.pushPage(AppPage.Album(track.albumId)) },
                            onSwipeToQueue = { player.queueAdd(track) },
                        )
                    }
                }

                is SearchRow.AlbumRow -> {
                    val album = rememberEntryValue(row.album)
                    ListItem(
                        title = album?.name ?: "",
                        subtitle = album?.artist ?: "",
                        library = library,
                        cover = album?.cover ?: CoverModel.None,
                        onClick = album?.let { { nav.pushPage(AppPage.Album(it.id)) } },
                    )
                }

                is SearchRow.ArtistRow -> {
                    val artist = rememberEntryValue(row.artist)
                    ListItem(
                        title = artist?.name ?: "",
                        library = library,
                        cover = artist?.cover ?: CoverModel.None,
                        onClick = artist?.let { { nav.pushPage(AppPage.Artist(it.id)) } },
                    )
                }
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

@Composable
private fun SearchMessage(message: String) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Text(message, style = AppTextStyles.listSubtitle, textAlign = TextAlign.Center)
    }
}

internal sealed interface SearchRow {
    data class Header(val title: String) : SearchRow
    data class TrackRow(val track: Entry<Track>) : SearchRow
    data class AlbumRow(val album: Entry<Album>) : SearchRow
    data class ArtistRow(val artist: Entry<Artist>) : SearchRow
}

/**
 * The three answers as one list: a heading in front of the hits of each kind that has any, in
 * a fixed order. The hits are the lists' own handles, so naming every row costs a handle and
 * not a read; only the rows the page actually draws are read.
 */
internal fun searchRows(
    tracks: LazyList<Track>?,
    albums: LazyList<Album>?,
    artists: LazyList<Artist>?,
): List<SearchRow> {
    if (tracks == null || albums == null || artists == null) return emptyList()

    val rows = ArrayList<SearchRow>(tracks.size + albums.size + artists.size + 3)
    if (tracks.size > 0) {
        rows += SearchRow.Header("Tracks")
        for (i in 0 until tracks.size) rows += SearchRow.TrackRow(tracks[i])
    }
    if (albums.size > 0) {
        rows += SearchRow.Header("Albums")
        for (i in 0 until albums.size) rows += SearchRow.AlbumRow(albums[i])
    }
    if (artists.size > 0) {
        rows += SearchRow.Header("Artists")
        for (i in 0 until artists.size) rows += SearchRow.ArtistRow(artists[i])
    }
    return rows
}
