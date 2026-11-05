/*
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
*/

package ch.vitomaiocchi.navidromeclient.player.interfaces

import ch.vitomaiocchi.navidromeclient.player.interfaces.types.AudioRequest
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.EngineEvent
import kotlinx.coroutines.flow.Flow

/**
 * Plays exactly one item at a time. It owns no queue and no policy: callers decide
 * which item to [load], and the engine reports what happened through [events].
 *
 * All members must be called on the application main thread, and all of them must
 * return quickly: no disk, no network, no waiting. Callers resolve everything the
 * request needs before calling [load].
 */
interface AudioEngine {

    /** Hot stream of engine events. Collecting never replays old events. */
    val events: Flow<EngineEvent>

    /**
     * Current playback position in milliseconds, clamped to zero. Cheap to read, but
     * callers must poll it at most every 250-500 ms, only while playing and only
     * while someone observes it. Never per frame.
     */
    val positionMs: Long

    /** Duration of the loaded item in milliseconds, or zero while unknown. */
    val durationMs: Long

    /** Replaces the current item and prepares it without starting playback. */
    fun load(request: AudioRequest)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    /** Releases the underlying player. Safe to call more than once. */
    fun release()
}