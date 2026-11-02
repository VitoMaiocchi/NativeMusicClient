/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons

private val Tabs: List<Tab> = listOf(
    Tab("Playlists", AppIcons.QueueMusic, AppPage.Playlists),
    Tab("Albums", AppIcons.Album, AppPage.Albums),
    Tab("Tracks", AppIcons.MusicNote, AppPage.Tracks),
    Tab("Search", AppIcons.Search, AppPage.Search),
    Tab("Settings", AppIcons.Settings, AppPage.Settings),
)

private data class Tab(val label: String, val icon: ImageVector, val page: AppPage)

@Composable
internal fun NavigationBarWidget(nav: AppNavigationViewModel, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(Color.Black)
            .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tabs.forEach { tab ->
            IconButton(
                onClick = { nav.pushPage(tab.page, newStack = true) },
                modifier = Modifier.size(BarIconButton),
            ) {
                Icon(tab.icon, contentDescription = tab.label, Modifier.size(BarIcon), tint = Color.White)
            }
        }
    }
}

private val BarIconButton = 48.dp
private val BarIcon = 24.dp
