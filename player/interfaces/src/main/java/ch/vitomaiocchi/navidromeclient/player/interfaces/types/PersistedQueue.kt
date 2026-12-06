/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.player.interfaces.types

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.QueueItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList

//contains full tracks so the queue can be restored offline
data class PersistedQueue(
    val context: TrackList,
    val contextNext: Int,
    val contextAnchor: String?,
    val contextHasMore: Boolean,
    val history: List<QueueItem>,
    val current: QueueItem?,
    val active: List<QueueItem>,
    val passive: List<QueueItem>,
    val nextUid: Long,
)
