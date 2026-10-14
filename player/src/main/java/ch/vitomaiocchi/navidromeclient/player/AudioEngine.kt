package ch.vitomaiocchi.navidromeclient.player

import kotlinx.coroutines.flow.Flow

/**
 * What the player asks an audio backend to play. The fields are what the
 * backend cannot infer for itself: where to fetch from, and the metadata the
 * platform shows while it plays.
 */
internal data class AudioRequest(
    val mediaId: String,
    val uri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    /** Extra request headers the url needs, if any (empty for a plain url). */
    val headers: Map<String, String> = emptyMap(),
)

/** A backend telling the player that something it did not ask for happened. */
internal sealed interface AudioEngineEvent {
    /** The backend is filling its buffer; playback has not begun. */
    data object Buffering : AudioEngineEvent

    /** The current item is loaded and ready to play. */
    data object Ready : AudioEngineEvent

    /** The current item played to the end on its own. */
    data object Ended : AudioEngineEvent

    /** The backend could not play the current item. */
    data class Failed(val cause: Throwable? = null) : AudioEngineEvent
}

/**
 * The seam between the player's policy and the thing that makes sound. The
 * player decides what plays and when; the backend only obeys and reports
 * position, duration and the events above. That is what lets the whole queue
 * and transport policy be tested on the JVM, against a fake, with no device.
 *
 * Implementations must be safe to call from the thread the player runs on.
 */
internal interface AudioEngine {

    /** Events from the backend. Collected for the whole life of the engine. */
    val events: Flow<AudioEngineEvent>

    /** Where playback is, in milliseconds. */
    val positionMs: Long

    /** The current item's length, in milliseconds, or 0 while it is unknown. */
    val durationMs: Long

    /** Loads [request], replacing whatever was loaded. Does not start playback. */
    fun load(request: AudioRequest)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    /** Frees the backend. The player is done with it. */
    fun release()
}
