/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces.types

data class Persisted(
    val queue: PersistedQueue?,
    val playback: PersistedPlayback?,
)
