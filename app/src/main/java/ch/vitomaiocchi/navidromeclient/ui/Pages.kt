package ch.vitomaiocchi.navidromeclient.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel

// ---------- Navigation ----------

sealed interface AppPage {
    data object Playlists : AppPage
    data object Albums : AppPage
    data object Tracks : AppPage
    data object Search : AppPage
    data object StarredTracks : AppPage
    data class Album(val albumId: String) : AppPage
    data class Playlist(val playlistId: String) : AppPage
    data class Artist(val artistId: String) : AppPage
}

class AppNavigationViewModel : ViewModel() {
    var pageStack by mutableStateOf<List<AppPage>>(listOf(AppPage.Playlists))
        private set
    var playerState by mutableStateOf(PlayerState.Collapsed)
        private set

    fun pushPage(page: AppPage) { pageStack = pageStack + page }
    fun popPage() { if (pageStack.size > 1) pageStack = pageStack.dropLast(1) }
    fun setRoot(page: AppPage) { pageStack = listOf(page) }
    fun changePlayerState(state: PlayerState) { playerState = state }
}

// ---------- Pages (all placeholder data) ----------

@Composable
fun AppPageWidget(page: AppPage, nav: AppNavigationViewModel) {
    when (page) {
        AppPage.Playlists -> PageTemplate("Playlists", nav) {
            rows(6) { i ->
                if (i == 0) ListRow("Liked Songs") { nav.pushPage(AppPage.StarredTracks) }
                else ListRow("Playlist $i", "12 songs") { nav.pushPage(AppPage.Playlist("pl$i")) }
            }
        }

        AppPage.Albums -> PageTemplate("Albums", nav, columns = 4) {
            items(24) { i -> Tile("A$i") { nav.pushPage(AppPage.Album("album$i")) } }
        }

        AppPage.Tracks -> PageTemplate("Top Tracks", nav) { trackRows() }

        AppPage.Search -> Surface(Modifier.fillMaxSize(), color = PageBackground) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("Page not implemented: Search", color = PageForeground)
            }
        }

        AppPage.StarredTracks -> PageTemplate("Liked Songs", nav, cover = true) { trackRows() }

        is AppPage.Album -> PageTemplate("Album ${page.albumId}", nav, cover = true) { trackRows() }

        is AppPage.Playlist -> PageTemplate("Playlist ${page.playlistId}", nav, cover = true) { trackRows() }

        is AppPage.Artist -> PageTemplate("Artist ${page.artistId}", nav, cover = true, columns = 3) {
            items(6) { i ->
                Column(Modifier.padding(bottom = 12.dp)) {
                    Tile("Cover") { nav.pushPage(AppPage.Album("album$i")) }
                    Text(
                        "Album $i",
                        Modifier.padding(horizontal = 4.dp),
                        color = PageForeground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// ---------- Building blocks ----------

/** Soft pastel page background. */
private val PageBackground = Color(0xFFF3EEDF) // warm cream
private val PageSurface = Color(0xFFE8DFC8)    // slightly deeper cream for covers/tiles
private val PageForeground = Color(0xFF3A3A3A) // dark text, readable on pastels
private val PageForegroundMuted = Color(0xFF6B6558)

private fun LazyGridScope.rows(count: Int, content: @Composable (Int) -> Unit) =
    items(count, span = { GridItemSpan(maxLineSpan) }) { content(it) }

private fun LazyGridScope.trackRows() = rows(30) { ListRow("Track $it", "Artist") }

@Composable
private fun ListRow(title: String, subtitle: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(PageSurface))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = PageForeground)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PageForegroundMuted)
            }
        }
    }
}

@Composable
private fun Tile(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(4.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(PageSurface)
            .clickable(onClick = onClick),
        Alignment.Center,
    ) { Text(label, color = PageForeground) }
}

/** Scrolling page with a header (optional cover + title) and a pinned top bar that fades in on scroll. */
@Composable
private fun PageTemplate(
    title: String,
    nav: AppNavigationViewModel,
    cover: Boolean = false,
    columns: Int = 1,
    content: LazyGridScope.() -> Unit,
) {
    val gridState = rememberLazyGridState()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val barHeight = topInset + 56.dp
    val background = PageBackground

    // Rough stand-in for the Flutter "title passed under the bar" measurement.
    val fade by remember {
        derivedStateOf {
            if (gridState.firstVisibleItemIndex > 0) 1f
            else (gridState.firstVisibleItemScrollOffset / 300f).coerceIn(0f, 1f)
        }
    }

    Surface(Modifier.fillMaxSize(), color = background) {
        Box {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                contentPadding = PaddingValues(top = barHeight),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        if (cover) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 56.dp)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PageSurface),
                                Alignment.Center,
                            ) { Text("Cover", color = PageForeground) }
                        }
                        Text(
                            title,
                            Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            color = PageForeground,
                            style = if (cover) MaterialTheme.typography.titleLarge
                            else MaterialTheme.typography.headlineLarge,
                            textAlign = if (cover) TextAlign.Center else TextAlign.Start,
                        )
                    }
                }
                content()
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .background(background.copy(alpha = fade))
                    .padding(top = topInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (nav.pageStack.size > 1) {
                    IconButton(onClick = nav::popPage) { Text("←", color = PageForeground) }
                } else Spacer(Modifier.width(16.dp))
                Text(
                    title,
                    Modifier.alpha(fade),
                    color = PageForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}