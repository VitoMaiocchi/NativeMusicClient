/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.player.interfaces.AudioEngine
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlaybackStore
import ch.vitomaiocchi.navidromeclient.player.playback.PlaybackController
import kotlinx.coroutines.CoroutineScope

class PlayerController(
    library: MediaLibrary,
    engine: AudioEngine,
    store: PlaybackStore,
    scope: CoroutineScope,
) : PlaybackController(library, engine, store, scope)
