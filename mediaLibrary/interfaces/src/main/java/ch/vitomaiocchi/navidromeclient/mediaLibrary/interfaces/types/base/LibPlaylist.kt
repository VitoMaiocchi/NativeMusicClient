/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base

import kotlin.time.Duration

/** A playlist as the mediaLibrary tree knows it. */
data class LibPlaylist(
    val id: String,
    val name: String,
    val coverArt: String,
    val songCount: Int,
    val duration: Duration,
    val createdAt: Long? = null,
    val updatedAt: Long? = null,
    val ownerName: String = "",
)
