/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import kotlinx.coroutines.delay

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
