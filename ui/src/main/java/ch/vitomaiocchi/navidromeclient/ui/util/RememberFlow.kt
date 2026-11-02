/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import kotlinx.coroutines.flow.Flow

@Composable
internal fun <T> rememberFlow(vararg keys: Any?, producer: () -> Flow<T>): Flow<T> =
    remember(*keys) { producer() }

@Composable
internal fun <T> rememberEntryValue(entry: Entry<T>): T? {
    val resolved = remember { mutableStateOf(entry.peek()) }
    LaunchedEffect(entry) {
        val known = entry.peek()
        if (known != null) {
            resolved.value = known
            return@LaunchedEffect
        }
        entry.observe().collect { fetched -> if (fetched != null) resolved.value = fetched }
    }
    return resolved.value
}
