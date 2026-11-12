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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons

private val TopBarHeight = 64.dp

@Composable
private fun Title(page: AppPage, library: MediaLibrary): String = when (page) {
    AppPage.Playlists -> "Playlists"
    AppPage.Tracks -> "Tracks"
    AppPage.Albums -> "Albums"
    AppPage.Artists -> "Artists"
    AppPage.Settings -> "Settings"
    is AppPage.Album -> "Album"        // later: library lookup by page.albumId
    is AppPage.Playlist -> "Playlist"
    is AppPage.Artist -> "Artist"
}

@Composable
private fun Header(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    when (page) {
        is AppPage.Album, is AppPage.Playlist, is AppPage.Artists ->
            CoverHeader(title = Title(page, library), cover = null)
        else -> BigTitle(Title(page, library))
    }
}
private fun LazyListScope.content(
    page: AppPage,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    // Template: replace per page. Keys need a per-page prefix.
    items(50, key = { "${page::class.simpleName}_$it" }) {
        Text("Item $it", Modifier.padding(16.dp))
    }
}

@Composable
internal fun Background(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    val page = nav.pageStack.lastOrNull() ?: return

    Box(Modifier.fillMaxSize().background(Color(0xFFE3F2FD))) {
        key(nav.pageStack.size, page) {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = page.scrollIndex,
                initialFirstVisibleItemScrollOffset = page.scrollOffset,
            )

            DisposableEffect(listState) {
                onDispose {
                    page.scrollIndex = listState.firstVisibleItemIndex
                    page.scrollOffset = listState.firstVisibleItemScrollOffset
                }
            }

            val density = LocalDensity.current
            val fadePx = with(density) { TopBarHeight.toPx() }

            // 0f = header bottom is a full bar height above the bar's bottom edge or more,
            // 1f = header bottom has reached the bar's bottom edge (header fully behind the bar)
            val collapse = remember(listState, fadePx) {
                derivedStateOf {
                    val header = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == 0 }
                    if (header == null) {
                        1f // header is not on screen at all
                    } else {
                        // item.offset is relative to the content start (the bar's bottom edge),
                        // so this is the distance from the header's bottom to the bar's bottom
                        val remaining = header.size + header.offset
                        (1f - remaining / fadePx).coerceIn(0f, 1f)
                    }
                }
            }

            val barInset = TopBarHeight + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = barInset),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "header", contentType = "header") { Header(page, nav, library, player) }
                content(page, nav, library, player)
            }

            CollapsedTopBar(
                title = Title(page, library),
                onBack = if (nav.pageStack.size > 1) ({ nav.popPage() }) else null,
                progress = { collapse.value },
            )
        }
    }
}
@Composable
fun BigTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.displaySmall,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
    )
}

@Composable
fun CoverHeader(title: String, cover: Nothing?) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(220.dp)
                .background(Color.Gray, RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.height(12.dp))
        Text(text = title, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
fun CollapsedTopBar(title: String, onBack: (() -> Unit)?, progress: () -> Float) {
    // Background follows progress directly and ends fully opaque.
    // Title lags slightly so you see the header dim under the bar first.
    fun bgAlpha() = progress().coerceIn(0f, 1f)
    fun titleAlpha() = ((progress() - 0.3f) / 0.7f).coerceIn(0f, 1f)

    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = bgAlpha() }
                .background(MaterialTheme.colorScheme.surface)
        )
        Row(
            Modifier
                .statusBarsPadding()
                .height(64.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(AppIcons.ArrowBack, contentDescription = "Back")
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = titleAlpha() },
            )
        }
    }
}