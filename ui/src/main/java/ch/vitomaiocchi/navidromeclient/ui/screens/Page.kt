/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.lerp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import ch.vitomaiocchi.navidromeclient.ui.util.SortRow

private val BarHeight = 56.dp
private val TitleSlack = 16.dp
private val CoverHeight = 192.dp

private class HeaderCollapse(val distance: Float, initial: Float) : NestedScrollConnection {
    var offset by mutableFloatStateOf(initial)
    val progress get() = if (distance == 0f) 1f else offset / distance

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val used = minOf(-available.y, distance - offset).coerceAtLeast(0f)
        offset += used
        return Offset(0f, -used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val used = minOf(available.y, offset).coerceAtLeast(0f)
        offset -= used
        return Offset(0f, used)
    }
}

@Composable
internal fun Background(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val page = nav.pageStack.lastOrNull() ?: return

    Box(Modifier.fillMaxSize().background(AppColors.background)) {
        // Fresh scroll/collapse state per page instance, even if the same page is pushed twice
        key(nav.pageStack.size, page) {
            PageContent(page, nav, library, player)
        }
    }
}

@Composable
private fun PageContent(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val gridState = rememberLazyGridState(page.scrollIndex, page.scrollOffset)

    DisposableEffect(gridState) {
        onDispose {
            page.scrollIndex = gridState.firstVisibleItemIndex
            page.scrollOffset = gridState.firstVisibleItemScrollOffset
        }
    }

    val hasCover = page is AppPage.Album || page is AppPage.Playlist || page is AppPage.Artist
    val distance = with(LocalDensity.current) {
        (TitleSlack + if (hasCover) CoverHeight else 0.dp).toPx()
    }
    val wasScrolled = page.scrollIndex > 0 || page.scrollOffset > 0
    val collapse = remember { HeaderCollapse(distance, if (wasScrolled) distance else 0f) }

    Column(Modifier.fillMaxSize().nestedScroll(collapse)) {
        Header(page, nav, collapse, hasCover)

        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
        ) {
            content(page, nav, library, player)
        }
    }
}

@Composable
private fun Header(
    page: AppPage,
    nav: AppNavigationViewModel,
    collapse: HeaderCollapse,
    hasCover: Boolean,
) {
    val title = when (page) {
        AppPage.Playlists -> "Playlists"
        AppPage.Tracks -> "Tracks"
        AppPage.Albums -> "Albums"
        AppPage.Artists -> "Artists"
        AppPage.Settings -> "Settings"
        is AppPage.Album -> "Album"
        is AppPage.Playlist -> "Playlist"
        is AppPage.Artist -> "Artist"
    }
    val searchable = page as? AppPage.SortableList
    val expanded = 1f - collapse.progress
    val titleStyle = lerp(AppTextStyles.pageTitle, AppTextStyles.pageTitleBig, expanded)

    Column(
        Modifier
            .fillMaxWidth()
            .background(AppColors.background)
            .statusBarsPadding(),
    ) {
        if (hasCover) {
            Box(
                Modifier.fillMaxWidth().height(CoverHeight * expanded).clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(180.dp)
                        .graphicsLayer { alpha = expanded }
                        .background(Color.Gray, RoundedCornerShape(12.dp))
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().height(BarHeight + TitleSlack * expanded),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (nav.pageStack.size > 1) {
                IconButton(onClick = nav::popPage) {
                    Icon(AppIcons.ArrowBack, contentDescription = "Back", tint = AppColors.primary)
                }
            }

            Text(
                title,
                style = titleStyle,
                maxLines = 1,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )

            if (searchable != null && !searchable.editingQuery) {
                IconButton(onClick = { searchable.editingQuery = true }) {
                    Icon(AppIcons.Search, contentDescription = "Search", tint = AppColors.primary)
                }
            }
        }

        if (searchable != null && searchable.editingQuery) SearchField(searchable, title)

        if (searchable != null) SortRow(searchable)
    }
}

@Composable
private fun SearchField(page: AppPage.SortableList, title: String) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun close() {
        page.query = ""
        page.editingQuery = false
    }

    BackHandler(onBack = ::close)

    val shape = RoundedCornerShape(50)
    val textStyle = AppTextStyles.listTitle.copy(color = AppColors.primary)

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(shape)
            .border(1.dp, AppColors.primary, shape)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Search, contentDescription = null, tint = AppColors.primary)

        BasicTextField(
            value = page.query,
            onValueChange = { page.query = it },
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(AppColors.primary),
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).focusRequester(focus),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (page.query.isEmpty()) {
                        Text(
                            "Search ${title.lowercase()}",
                            style = textStyle.copy(color = AppColors.primary.copy(alpha = 0.5f)),
                            maxLines = 1,
                        )
                    }
                    field()
                }
            },
        )

        IconButton(onClick = ::close) {
            Icon(AppIcons.Close, contentDescription = "Close search", tint = AppColors.primary)
        }
    }
}

private fun LazyGridScope.content(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    if (page is AppPage.SortableList) {
        item(key = "query", span = { GridItemSpan(maxLineSpan) }, contentType = "filter") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Query", style = AppTextStyles.listTitle)
                Text(page.query.ifBlank { "All" }, style = AppTextStyles.listTitle)
            }
        }

        item(key = "sort", span = { GridItemSpan(maxLineSpan) }, contentType = "filter") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Sort by", style = AppTextStyles.listTitle)
                Text(page.sortType.toString(), style = AppTextStyles.listTitle)
            }
        }
    }

    item(key = "albums_title", span = { GridItemSpan(maxLineSpan) }, contentType = "section") {
        Text("Albums", Modifier.padding(16.dp), style = AppTextStyles.listTitle)
    }

    items(6, key = { "album_$it" }, contentType = { "album_card" }) {
        Text("Album $it", Modifier.padding(8.dp), style = AppTextStyles.listTitle)
    }

    item(key = "tracks_title", span = { GridItemSpan(maxLineSpan) }, contentType = "section") {
        Text("Tracks", Modifier.padding(16.dp), style = AppTextStyles.listTitle)
    }

    items(
        count = 20000,
        key = { "track_$it" },
        span = { GridItemSpan(maxLineSpan) },
        contentType = { "track" },
    ) {
        Text("Track $it", Modifier.padding(16.dp), style = AppTextStyles.listTitle)
    }
}