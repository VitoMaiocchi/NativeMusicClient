/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The single item audio engine contract the player drives: one request in, readiness, endings, interruptions and failures out.
*/

package ch.vitomaiocchi.navidromeclient.player.audio

import kotlinx.coroutines.flow.Flow

interface AudioEngine {
    val events: Flow<EngineEvent>

    val positionMs: Long

    val durationMs: Long

    fun load(request: AudioRequest)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun release()
}

data class AudioRequest(
    val mediaId: String,
    val uri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val headers: Map<String, String> = emptyMap(),
    val local: Boolean = false,
)

sealed interface EngineEvent {
    data object Buffering : EngineEvent

    data object Ready : EngineEvent

    data object Ended : EngineEvent

    data object Interrupted : EngineEvent

    data object Resumed : EngineEvent

    data class Failed(val error: Throwable) : EngineEvent
}
