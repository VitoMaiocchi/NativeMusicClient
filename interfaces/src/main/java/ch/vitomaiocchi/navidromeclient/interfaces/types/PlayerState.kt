package ch.vitomaiocchi.navidromeclient.interfaces.types

/**
 * [STOPPED] is reached by the player itself, when the queue runs out - there is no
 * stop() on Player, because stopping is not something the ui asks for, it is what
 * happens when playback finishes.
 */
enum class PlayerState {
    PLAYING,
    PAUSED,
    STOPPED,
    BUFFERING
}