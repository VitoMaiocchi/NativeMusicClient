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
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import ch.vitomaiocchi.navidromeclient.player.playback.ExoPlayerPlayer
import ch.vitomaiocchi.navidromeclient.player.queue.WindowPlayerQueue
import ch.vitomaiocchi.navidromeclient.player.store.FilePlayerStore

fun createPlayer(context: Context, library: MediaLibrary): Player =
    ExoPlayerPlayer(context, library, WindowPlayerQueue(), FilePlayerStore(context))
