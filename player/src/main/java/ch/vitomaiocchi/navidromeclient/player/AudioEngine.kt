/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The audio backend seam: the request the player sends, the events the backend reports and the engine interface it implements.
*/

package ch.vitomaiocchi.navidromeclient.player

import kotlinx.coroutines.flow.Flow

internal data class AudioRequest(
    val mediaId: String,
    val uri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val headers: Map<String, String> = emptyMap(),
    val isFile: Boolean = false,
)

internal sealed interface AudioEngineEvent {
    data object Buffering : AudioEngineEvent

    data object Ready : AudioEngineEvent

    data object Ended : AudioEngineEvent

    data object Interrupted : AudioEngineEvent

    data object Resumed : AudioEngineEvent

    data class Failed(val cause: Throwable? = null) : AudioEngineEvent
}

internal interface AudioEngine {

    val events: Flow<AudioEngineEvent>

    val positionMs: Long

    val durationMs: Long

    fun load(request: AudioRequest)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun updateArtwork(mediaId: String, artwork: ByteArray?) = Unit

    fun stop() = pause()

    fun release()
}
