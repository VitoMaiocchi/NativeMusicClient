/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base

import kotlin.time.Duration

/**
 * A song as the mediaLibrary tree knows it.
 *
 * This is deliberately not the whole wire model: it is the identity and display
 * fields plus one column per [ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType],
 * which is what the cache needs to order a list without asking the server.
 * Timestamps are milliseconds since the Unix epoch so SQLite can sort them.
 */
data class LibTrack(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String,
    val albumId: String,
    val coverArt: String,
    val userRating: Int,
    val duration: Duration,
    // Sort keys.
    val playCount: Long = 0,
    val playDate: Long? = null,
    val createdAt: Long? = null,
    val starredAt: Long? = null,
    // Identity / display.
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val year: Int? = null,
    val size: Long? = null,
)
