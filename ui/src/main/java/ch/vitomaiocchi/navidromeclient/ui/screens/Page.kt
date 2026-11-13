package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles

@Composable
internal fun Background(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val page = nav.pageStack.lastOrNull() ?: return

    Box(Modifier.fillMaxSize().background(AppColors.background)) {
        key(nav.pageStack.size, page) {
            val gridState = rememberLazyGridState(
                initialFirstVisibleItemIndex = page.scrollIndex,
                initialFirstVisibleItemScrollOffset = page.scrollOffset,
            )

            DisposableEffect(gridState) {
                onDispose {
                    page.scrollIndex = gridState.firstVisibleItemIndex
                    page.scrollOffset = gridState.firstVisibleItemScrollOffset
                }
            }

            val density = LocalDensity.current
            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val barPx = with(density) { 64.dp.toPx() }

            val collapse = remember(gridState, barPx) {
                derivedStateOf {
                    val header = gridState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == 0 }

                    if (header == null) {
                        1f
                    } else {
                        val scrolled = -header.offset.y.toFloat()
                        val end = maxOf(header.size.height - barPx, barPx * 0.5f)
                        val length = minOf(barPx, end)
                        val start = end - length

                        ((scrolled - start) / length).coerceIn(0f, 1f)
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                state = gridState,
                contentPadding = PaddingValues(top = statusBarTop),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(
                    key = "header",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "header",
                ) {
                    Header(nav, library, collapsed = false)
                }

                content(page, nav, library, player)
            }

            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = collapse.value }
                        .background(AppColors.background),
                )

                Box(
                    Modifier.graphicsLayer { alpha = collapse.value },
                ) {
                    Header(nav, library, collapsed = true)
                }
            }
        }
    }
}

@Composable
private fun Header(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    collapsed: Boolean
) {
    val page = nav.pageStack.lastOrNull() ?: return
    val title =  when (page) {
        AppPage.Playlists -> "Playlists"
        AppPage.Tracks -> "Tracks"
        AppPage.Albums -> "Albums"
        AppPage.Artists -> "Artists"
        AppPage.Settings -> "Settings"
        is AppPage.Album -> "Album"        // later: library lookup by page.albumId
        is AppPage.Playlist -> "Playlist"
        is AppPage.Artist -> "Artist"
    }

    if (collapsed) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(AppColors.background),
        ) {
            Row(
                Modifier
                    .statusBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (nav.pageStack.size > 1) {
                    IconButton(onClick = { nav.popPage() }) {
                        Icon(AppIcons.ArrowBack, contentDescription = "Back")
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }

                Text(
                    text = title,
                    style = AppTextStyles.pageTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        when (page) {
            is AppPage.Album, is AppPage.Playlist, is AppPage.Artists -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(220.dp)
                            .background(Color.Gray, RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(title, style = AppTextStyles.pageTitleBig)
                }
            }

            else -> Text(
                text = title,
                style = AppTextStyles.pageTitleBig,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
            )
        }
    }
}


private fun LazyGridScope.content(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {

    // Template body: replace per page. Keys need unique prefixes across the whole grid.
    item(
        key = "albums_title",
        span = { GridItemSpan(maxLineSpan) },
        contentType = "section",
    ) {
        Text(
            "Albums",
            Modifier.padding(16.dp),
            style = AppTextStyles.listTitle,
        )
    }

    items(
        count = 6,
        key = { "album_$it" },
        contentType = { "album_card" },
    ) {
        Text("Album $it", Modifier.padding(8.dp),
            style = AppTextStyles.listTitle) // one grid cell
    }

    item(
        key = "tracks_title",
        span = { GridItemSpan(maxLineSpan) },
        contentType = "section",
    ) {
        Text(
            "Tracks",
            Modifier.padding(16.dp),
            style = AppTextStyles.listTitle,
        )
    }

    items(
        count = 20000,
        key = { "track_$it" },
        span = { GridItemSpan(maxLineSpan) },
        contentType = { "track" },
    ) {
        Text("Track $it", Modifier.padding(16.dp),
            style = AppTextStyles.listTitle)
    }
}