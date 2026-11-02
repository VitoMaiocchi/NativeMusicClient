/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Watches playback position and reports a play once enough of the track has been heard.
*/

package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class Scrobbler(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
    private val now: () -> Long = { System.currentTimeMillis() },
) {

    private var track: Track? = null
    private var thresholdMs: Long = Long.MAX_VALUE
    private var reported = false

    fun onTrack(track: Track) {
        this.track = track
        val durationMs = track.duration.inWholeMilliseconds
        thresholdMs = if (durationMs > 0) minOf(durationMs / 2, ONE_MINUTE_MS) else ONE_MINUTE_MS
        reported = false
    }

    fun onPosition(positionMs: Long) {
        val playing = track ?: return
        if (reported || positionMs < thresholdMs) return
        reported = true
        scope.launch {
            runCatching { library.scrobble(playing, now().milliseconds) }
        }
    }

    fun reset() {
        track = null
        thresholdMs = Long.MAX_VALUE
        reported = false
    }

    private companion object {
        const val ONE_MINUTE_MS = 60_000L
    }
}
