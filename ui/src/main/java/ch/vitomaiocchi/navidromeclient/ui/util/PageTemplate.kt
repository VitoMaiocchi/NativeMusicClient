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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes
import ch.vitomaiocchi.navidromeclient.ui.theme.AppTextStyles
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

private val TopBarHeight = 56.dp

private val TitleFadeSpan = 32.dp

private val PlaylistCoverInset = 72.dp

@Composable
internal fun PageTemplate(
    title: String,
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    cover: MediaItem? = null,
    columns: Int = 1,
    rowSpacing: Dp = 0.dp,
    columnSpacing: Dp = 0.dp,
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    subheader: (@Composable () -> Unit)? = null,
    content: LazyGridScope.() -> Unit,
) {
    val gridState = rememberLazyGridState()
    val page = nav.pageStack.last()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val offline by rememberFlow(library) { library.offline() }.collectAsState(initial = false)
    val barHeight = topInset + TopBarHeight
    val density = LocalDensity.current
    val barBottom = with(density) { barHeight.toPx() }
    val fadeSpan = with(density) { TitleFadeSpan.toPx() }

    var searching by remember(title) { mutableStateOf(searchQuery?.isNotEmpty() == true) }
    val closeSearch = {
        onSearchQueryChange?.invoke("")
        searching = false
    }
    var titleBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val opacity = remember {
        derivedStateOf { ((barBottom - titleBottom) / fadeSpan).coerceIn(0f, 1f) }
    }
    val barTitleShowing by remember { derivedStateOf { opacity.value > 0.5f } }

//    LaunchedEffect(gridState) {
//        if (page.scrollFactor > 0f) gridState.restoreScroll(page.scrollFactor)
//        var latest = page.scrollFactor
//        try {
//            snapshotFlow { gridState.isScrollInProgress to gridState.scrollFraction() }
//                .collect { (scrolling, fraction) ->
//                    latest = fraction
//                    if (!scrolling) page.scrollFactor = fraction
//                }
//        } finally {
//            page.scrollFactor = latest
//        }
//    }

    val scrollGate = rememberScrollGate(gridState)

    Surface(Modifier.fillMaxSize(), color = AppColors.background) {
        Box {
            CompositionLocalProvider(LocalScrollGate provides scrollGate) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    state = gridState,
                    verticalArrangement = Arrangement.spacedBy(rowSpacing),
                    horizontalArrangement = Arrangement.spacedBy(columnSpacing),
                ) {
                    row {
                        PageHeader(
                            title = title,
                            library = library,
                            cover = cover,
                            topInset = topInset,
                            offline = offline && !barTitleShowing,
                            searchQuery = searchQuery,
                            onSearchQueryChange = onSearchQueryChange,
                            searching = searching && !barTitleShowing,
                            onOpenSearch = { searching = true },
                            onCloseSearch = closeSearch,
                            onTitleBottom = { titleBottom = it },
                        )
                    }
                    if (subheader != null) {
                        row { subheader() }
                    }
                    content()
                }
            }
            TitleBar(
                title = title,
                nav = nav,
                topInset = topInset,
                barHeight = barHeight,
                offline = offline && barTitleShowing,
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                searching = searching && barTitleShowing,
                showSearch = barTitleShowing,
                onOpenSearch = { searching = true },
                onCloseSearch = closeSearch,
            ) { opacity.value }
        }
    }
}

@Composable
private fun PageHeader(
    title: String,
    library: MediaLibrary,
    cover: MediaItem?,
    topInset: Dp,
    offline: Boolean,
    searchQuery: String?,
    onSearchQueryChange: ((String) -> Unit)?,
    searching: Boolean,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onTitleBottom: (Float) -> Unit,
) {
    Box(Modifier.fillMaxWidth()) {
        if (cover != null) {
            AlbumArtBlurred(
                cover,
                library,
                Modifier.fillMaxWidth().aspectRatio(1f),
                opacity = 0.25f,
                fade = true,
            )
        }
        Column(Modifier.fillMaxWidth()) {
            if (cover == null) {
                HeaderTitle(
                    title = title,
                    style = AppTextStyles.pageTitleBig,
                    padding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp + topInset, bottom = 16.dp),
                    textAlign = TextAlign.Start,
                    offline = offline,
                    searchQuery = searchQuery,
                    onSearchQueryChange = onSearchQueryChange,
                    searching = searching,
                    onOpenSearch = onOpenSearch,
                    onCloseSearch = onCloseSearch,
                    onTitleBottom = onTitleBottom,
                )
            } else {
                AlbumArt(
                    cover,
                    library,
                    Modifier
                        .fillMaxWidth()
                        .padding(start = PlaylistCoverInset, end = PlaylistCoverInset, top = PlaylistCoverInset)
                        .aspectRatio(1f),
                    corner = AppSizes.fullArtCorner,
                    contentDescription = title,
                    blurredBackdrop = true,
                    size = CoverSize.Full,
                )
                HeaderTitle(
                    title = title,
                    style = AppTextStyles.fullTitle,
                    padding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    textAlign = TextAlign.Center,
                    offline = offline,
                    searchQuery = searchQuery,
                    onSearchQueryChange = onSearchQueryChange,
                    searching = searching,
                    onOpenSearch = onOpenSearch,
                    onCloseSearch = onCloseSearch,
                    onTitleBottom = onTitleBottom,
                )
            }
        }
    }
}

@Composable
private fun HeaderTitle(
    title: String,
    style: TextStyle,
    padding: PaddingValues,
    textAlign: TextAlign,
    offline: Boolean,
    searchQuery: String?,
    onSearchQueryChange: ((String) -> Unit)?,
    searching: Boolean,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onTitleBottom: (Float) -> Unit,
) {
    val searchable = searchQuery != null && onSearchQueryChange != null

    Row(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onTitleBottom(it.positionInRoot().y + it.size.height) }
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searching && searchable) {
            QueryField(
                value = searchQuery.orEmpty(),
                onValueChange = onSearchQueryChange,
                style = style,
                modifier = Modifier.weight(1f),
                onClose = onCloseSearch,
            )
        } else {
            Row(
                Modifier.weight(1f),
                horizontalArrangement = if (textAlign == TextAlign.Center) Arrangement.Center else Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    Modifier.weight(1f, fill = false),
                    style = style,
                    textAlign = textAlign,
                )
                if (offline) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        AppIcons.CloudOff,
                        contentDescription = "Offline",
                        tint = AppColors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (searchable) {
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier.size(40.dp).testTag(SearchButtonTag),
                ) {
                    Icon(
                        AppIcons.Search,
                        contentDescription = "Search",
                        tint = AppColors.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TitleBar(
    title: String,
    nav: AppNavigationViewModel,
    topInset: Dp,
    barHeight: Dp,
    offline: Boolean,
    searchQuery: String?,
    onSearchQueryChange: ((String) -> Unit)?,
    searching: Boolean,
    showSearch: Boolean,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    opacity: () -> Float,
) {
    val searchable = searchQuery != null && onSearchQueryChange != null
    val fade = Modifier.graphicsLayer { alpha = opacity() }

    Row(
        Modifier
            .fillMaxWidth()
            .height(barHeight)
            .drawBehind {
                drawRect(AppColors.background.copy(alpha = if (searching && searchable) 1f else opacity()))
            }
            .padding(top = topInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (nav.pageStack.size > 1) {
            IconButton(onClick = nav::popPage) {
                Icon(AppIcons.ArrowBack, contentDescription = "Back", tint = AppColors.textPrimary)
            }
        } else {
            Spacer(Modifier.width(16.dp))
        }
        if (searching && searchable) {
            QueryField(
                value = searchQuery.orEmpty(),
                onValueChange = onSearchQueryChange,
                style = AppTextStyles.pageTitle,
                modifier = Modifier.weight(1f).graphicsLayer { alpha = opacity() },
                onClose = onCloseSearch,
            )
        } else {
            Row(Modifier.weight(1f).then(fade), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    Modifier
                        .weight(1f, fill = false)
                        .padding(start = 8.dp, end = if (searchable && !offline) 8.dp else 16.dp),
                    style = AppTextStyles.pageTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (offline) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        AppIcons.CloudOff,
                        contentDescription = "Offline",
                        tint = AppColors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (searchable && showSearch) {
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier.size(40.dp).testTag(SearchButtonTag).then(fade),
                ) {
                    Icon(
                        AppIcons.Search,
                        contentDescription = "Search",
                        tint = AppColors.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

internal const val GridRowContentType = "grid-row"

private const val GridSingleContentType = "grid-single"

private fun LazyGridScope.row(content: @Composable () -> Unit) =
    item(span = { GridItemSpan(maxLineSpan) }, contentType = GridSingleContentType) { content() }

internal fun LazyGridScope.rows(count: Int, content: @Composable (Int) -> Unit) =
    items(
        count,
        span = { GridItemSpan(maxLineSpan) },
        contentType = { GridRowContentType },
    ) { content(it) }

internal const val SortSelectorTag = "sort-selector"

private enum class SortChoice(val label: String, val sortType: SortType) {
    STARRED("Starred", SortType.STARRED_DATE),
    TOP("Top Rated", SortType.TOP_RATED),
    MOST_PLAYED("Most Played", SortType.MOST_PLAYED),
    RECENTLY_LISTENED("Last Played", SortType.RECENTLY_LISTENED),
    RECENTLY_ADDED("New", SortType.RECENTLY_ADDED),
}

internal const val QueryFieldTag = "query-field"

internal const val SearchButtonTag = "search-button"

private const val QueryDebounceMillis = 300L

@Composable
internal fun QueryField(
    value: String,
    onValueChange: (String) -> Unit,
    style: TextStyle,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text("Search", style = style, color = AppColors.textSecondary, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag(QueryFieldTag),
                textStyle = style.copy(color = AppColors.textPrimary),
                cursorBrush = SolidColor(AppColors.textPrimary),
                singleLine = true,
            )
        }
        IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
            Icon(
                AppIcons.Close,
                contentDescription = "Close search",
                tint = AppColors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun rememberSettledQuery(query: String): String {
    var settled by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        delay(QueryDebounceMillis)
        settled = query
    }
    return settled
}

@Composable
internal fun SortSelector(selected: SortType, onSelect: (SortType) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(SortSelectorTag),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SortChoice.entries.forEach { choice ->
            val active = choice.sortType == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(if (active) AppColors.textPrimary else AppColors.elevated)
                    .clickable { onSelect(choice.sortType) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    choice.label,
                    style = AppTextStyles.listSubtitle,
                    color = if (active) AppColors.background else AppColors.textPrimary,
                )
            }
        }
    }
}

private const val SpinnerDelayMillis = 150L

@Composable
internal fun LoadingPage() {
    val backdrop = Modifier.fillMaxSize()
    if (!rememberSpinnerVisible()) {
        Surface(backdrop, color = AppColors.background) {}
        return
    }
    Surface(backdrop, color = AppColors.background) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            CircularProgressIndicator(color = AppColors.progressIndicators)
        }
    }
}

@Composable
private fun rememberSpinnerVisible(): Boolean {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SpinnerDelayMillis)
        visible = true
    }
    return visible
}

@Composable
internal fun <T> rememberFlow(vararg keys: Any?, producer: () -> Flow<T>): Flow<T> =
    remember(*keys) { producer() }

@Composable
internal fun <T> rememberEntryValue(entry: Entry<T>): T? {
    val resolved = remember { mutableStateOf(entry.peek()) }
    val gate = LocalScrollGate.current
    LaunchedEffect(entry, gate) {
        val known = entry.peek()
        if (known != null) {
            resolved.value = known
            return@LaunchedEffect
        }
        gate.awaitIdle()
        entry.observe().collect { fetched -> if (fetched != null) resolved.value = fetched }
    }
    return resolved.value
}

private fun LazyGridState.scrollFraction(): Float {
    val info = layoutInfo
    if (info.totalItemsCount == 0) return 0f
    val first = info.visibleItemsInfo.firstOrNull() ?: return 0f
    val itemHeight = first.size.height.coerceAtLeast(1)
    return ((first.index - first.offset.y / itemHeight.toFloat()) / info.totalItemsCount).coerceIn(0f, 1f)
}

private suspend fun LazyGridState.restoreScroll(fraction: Float) {
    val info = snapshotFlow { layoutInfo }.first { it.totalItemsCount > 0 }
    val position = fraction * info.totalItemsCount
    val index = position.toInt().coerceIn(0, info.totalItemsCount - 1)
    val itemHeight = info.visibleItemsInfo.firstOrNull()?.size?.height ?: 0
    scrollToItem(index, ((position - index) * itemHeight).roundToInt())
}
