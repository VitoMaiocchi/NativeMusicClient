/*
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
*/

package ch.vitomaiocchi.navidromeclient.player.interfaces.types

/**
 * What the engine reports. Every event refers to the item passed to the last `AudioEngine.load`.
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
