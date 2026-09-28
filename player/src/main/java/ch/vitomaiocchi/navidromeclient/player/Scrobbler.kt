package ch.vitomaiocchi.navidromeclient.player

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Reports a play once the listener has heard enough of it: at least half the
 * track, or a minute, whichever comes first. Each play is counted once - a
 * second look at the position, however many the ticker makes, reports nothing
 * more. A new track (or the same track started again) begins a new play.
 *
 * The report leaves on [scope] so a slow server never blocks the clock.
 */
internal class Scrobbler(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
    private val now: () -> Long = { System.currentTimeMillis() },
) {

    private var trackId: String? = null
    private var thresholdMs: Long = Long.MAX_VALUE
    private var reported = false

    fun onTrack(track: Track) {
        trackId = track.id
        val durationMs = track.duration.inWholeMilliseconds
        thresholdMs = if (durationMs > 0) minOf(durationMs / 2, ONE_MINUTE_MS) else ONE_MINUTE_MS
        reported = false
    }

    fun onPosition(positionMs: Long) {
        val id = trackId ?: return
        if (reported || positionMs < thresholdMs) return
        reported = true
        scope.launch {
            // A failed scrobble is not worth taking playback down for.
            runCatching { library.scrobble(id, now().milliseconds) }
        }
    }

    fun reset() {
        trackId = null
        thresholdMs = Long.MAX_VALUE
        reported = false
    }

    private companion object {
        const val ONE_MINUTE_MS = 60_000L
    }
}
