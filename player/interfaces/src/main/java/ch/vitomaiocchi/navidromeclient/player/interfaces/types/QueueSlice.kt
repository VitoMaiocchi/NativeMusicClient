/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces.types

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track

sealed interface QueueSlice {
    data class QueueTrack(val track: Track) : QueueSlice
    data class TrackListSlice( //includes start until end-1
        val start: Int,
        val end: Int
    ) : QueueSlice
}