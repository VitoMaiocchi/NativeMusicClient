/*
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
*/

package ch.vitomaiocchi.navidromeclient.player.interfaces.types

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
