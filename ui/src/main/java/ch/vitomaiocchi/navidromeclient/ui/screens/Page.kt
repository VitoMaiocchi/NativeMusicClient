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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

private val BarHeight = 64.dp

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
private fun BoxScope.PageContent(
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

    val collapse = rememberHeaderCollapse(gridState)
    val searchable = page as? AppPage.SortableList

    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        state = gridState,
        contentPadding = WindowInsets.statusBars.only(WindowInsetsSides.Top).asPaddingValues(),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(
            key = "header",
            span = { GridItemSpan(maxLineSpan) },
            contentType = "header",
        ) {
            Header(page, nav, library, collapsed = false)
        }

        content(page, nav, library, player)
    }

    Box(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .graphicsLayer {
                // Both reads are draw-phase only, so no recomposition
                val value = collapse.value
                alpha = if (searchable?.editingQuery == true) {
                    if (value >= 0.5f) 1f else 0f
                } else {
                    value
                }
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .background(AppColors.background),
    ) {
        Header(page, nav, library, collapsed = true)
    }
}

/** 0f = expanded header fully visible, 1f = scrolled far enough that the compact bar is fully shown. */
@Composable
private fun rememberHeaderCollapse(gridState: LazyGridState): State<Float> {
    val barPx = with(LocalDensity.current) { BarHeight.toPx() }

    return remember(gridState, barPx) {
        derivedStateOf {
            // The header is item 0, so if it's visible it's the first entry
            val header = gridState.layoutInfo.visibleItemsInfo
                .firstOrNull()
                ?.takeIf { it.index == 0 }
                ?: return@derivedStateOf 1f

            val end = maxOf(header.size.height - barPx, barPx / 2)
            val length = minOf(barPx, end)

            ((-header.offset.y - (end - length)) / length).coerceIn(0f, 1f)
        }
    }
}

@Composable
private fun Header(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    collapsed: Boolean,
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

    if (collapsed) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(AppColors.background)
                .statusBarsPadding()
                .height(64.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (nav.pageStack.size > 1)
                IconButton(onClick = nav::popPage) {
                    Icon(AppIcons.ArrowBack, contentDescription = "Back", tint = AppColors.primary)
                }

            if (searchable != null)
                SearchTitle(searchable, title, AppTextStyles.pageTitle, Modifier.weight(1f))
            else
                Text(title, style = AppTextStyles.pageTitle, maxLines = 1)
        }
    } else {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            if (page is AppPage.Album || page is AppPage.Playlist || page is AppPage.Artist) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(180.dp)
                        .background(Color.Gray, RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.height(12.dp))
            }

            if (searchable != null) {
                SearchTitle(searchable, title, AppTextStyles.pageTitleBig, Modifier.fillMaxWidth())
                SortRow(searchable)
            } else {
                Text(title, style = AppTextStyles.pageTitleBig)
            }
        }
    }
}

@Composable
private fun SearchTitle(
    page: AppPage.SortableList,
    title: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (page.editingQuery) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }

            BackHandler {
                page.query = ""
                page.editingQuery = false
            }

            BasicTextField(
                value = page.query,
                onValueChange = { page.query = it },
                singleLine = true,
                textStyle = style.copy(color = AppColors.primary),
                cursorBrush = SolidColor(AppColors.primary),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            IconButton(
                onClick = {
                    page.query = ""
                    page.editingQuery = false
                },
            ) {
                Icon(AppIcons.Close, contentDescription = "Close search", tint = AppColors.primary)
            }
        } else {
            Text(title, style = style, maxLines = 1, modifier = Modifier.weight(1f))
            IconButton(onClick = { page.editingQuery = true }) {
                Icon(AppIcons.Search, contentDescription = "Search", tint = AppColors.primary)
            }
        }
    }
}

private val SortOrder = listOf(
    SortType.STARRED_DATE,
    SortType.TOP_RATED,
    SortType.RECENTLY_ADDED,
    SortType.RECENTLY_LISTENED,
    SortType.MOST_PLAYED,
)

@Composable
private fun SortRow(page: AppPage.SortableList) {
    val selected = page.sortType

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SortOrder.forEach { type ->
            SortChip(
                label = type.label,
                selected = type == selected,
                onClick = { page.sortType = type },
            )
        }
    }
}

private val SortType.label: String
    get() = when (this) {
        SortType.STARRED_DATE -> "Liked"
        SortType.TOP_RATED -> "Top Rated"
        SortType.RECENTLY_ADDED -> "New"
        SortType.RECENTLY_LISTENED -> "Last Played"
        SortType.MOST_PLAYED -> "Most Played"
    }
@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        maxLines = 1,
        fontSize = 14.sp,
        color = if (selected) AppColors.background else AppColors.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AppColors.primary else AppColors.background)
            .border(1.dp, AppColors.primary, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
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