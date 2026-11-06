/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.player.audio.Media3AudioEngine
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerQueue
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import kotlinx.coroutines.CoroutineScope

class PlayerController(
    context: Context,
    library: MediaLibrary,
    queue: PlayerQueue,
    store: PlayerStore,
    scope: CoroutineScope,
) : PlaybackController(library, Media3AudioEngine(context), queue, store, scope)
