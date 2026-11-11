package ch.vitomaiocchi.navidromeclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.ui.AppNavigationViewModel

@Composable
internal fun PlayerFull(
    nav: AppNavigationViewModel,
    library: MediaLibrary,
    player: Player,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFE8F5E9)),
        contentAlignment = Alignment.Center,
    ) {
        Text("PlayerFull")
    }
}

@Composable
internal fun PlayerCompact(
    library: MediaLibrary,
    player: Player,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFFFF3E0)),
        contentAlignment = Alignment.Center,
    ) {
        Text("PlayerCompact")
    }
}