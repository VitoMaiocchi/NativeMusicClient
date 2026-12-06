/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces.types

import kotlin.time.Duration

data class PersistedPlayback(
    val currentUid: Long?, //queue item the position belongs to
    val position: Duration,
    val wasPlaying: Boolean, //so playback can resume after a restart
)
