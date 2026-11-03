/*
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
*/

package ch.vitomaiocchi.navidromeclient.player.interfaces

import kotlinx.coroutines.flow.Flow

/**
 * One track to play. [local] tells the engine that no network cache should be used.
 */
data class AudioRequest(
    val mediaId: String,
    val uri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val headers: Map<String, String> = emptyMap(),
    val local: Boolean = false,
)

/**
 * What the engine reports. Every event refers to the item passed to the last [AudioEngine.load].
 */
sealed interface EngineEvent {
    /** The item is preparing or rebuffering. */
    data object Buffering : EngineEvent

    /** The item is prepared and can be played. Never means "playing". */
    data object Ready : EngineEvent

    /** Playback reached the end of the item. At most once per load. */
    data object Ended : EngineEvent

    /** The system suspended us (audio focus loss, becoming noisy). Not a user pause. */
    data object Interrupted : EngineEvent

    /** The system resumed us after [Interrupted]. */
    data object Resumed : EngineEvent

    /** The item could not be prepared or played. The engine keeps no state about it. */
    data class Failed(val cause: Throwable? = null) : EngineEvent
}

/**
 * Plays exactly one item at a time. It owns no queue and no policy: callers decide
 * which item to [load], and the engine reports what happened through [events].
 *
 * All members must be called on the application main thread.
 */
interface AudioEngine {

    /** Hot stream of engine events. Collecting never replays old events. */
    val events: Flow<EngineEvent>

    /** Current playback position in milliseconds, clamped to zero. */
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
