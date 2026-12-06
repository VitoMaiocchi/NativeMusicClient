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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal class Scrobbler(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
    private val now: () -> Long = { System.currentTimeMillis() },
) {

    private var track: Track? = null
    private var thresholdMs: Long = Long.MAX_VALUE
    private var reported = false
    private var listenedMs = 0L
    private var lastPositionMs = -1L

    fun onTrack(track: Track) {
        this.track = track
        listenedMs = 0
        lastPositionMs = -1L
        val durationMs = track.duration.inWholeMilliseconds
        thresholdMs = when {
            durationMs < MIN_TRACK_MS -> Long.MAX_VALUE
            else -> minOf(durationMs / 2, MAX_THRESHOLD_MS)
        }
        reported = false
    }

    fun onPosition(positionMs: Long) {
        val playing = track ?: return
        val previous = lastPositionMs
        lastPositionMs = positionMs
        if (previous >= 0) {
            val delta = positionMs - previous
            if (delta in 0..MAX_STEP_MS) listenedMs += delta
        }
        if (reported || listenedMs < thresholdMs) return
        reported = true
        scope.launch(Dispatchers.IO) {
            runCatching { library.scrobble(playing, now().milliseconds) }
        }
    }

    fun reset() {
        track = null
        thresholdMs = Long.MAX_VALUE
        reported = false
        listenedMs = 0
        lastPositionMs = -1L
    }

    private companion object {
        const val MAX_STEP_MS = 2_000L

        const val MIN_TRACK_MS = 30_000L

        const val MAX_THRESHOLD_MS = 240_000L
    }
}
