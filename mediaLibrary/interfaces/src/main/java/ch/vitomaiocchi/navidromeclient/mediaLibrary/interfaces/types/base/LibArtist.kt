/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base

/**
 * An artist as the mediaLibrary tree knows it: display fields plus one column per
 * [ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType].
 */
data class LibArtist(
    val id: String,
    val name: String,
    val coverArt: String,
    val userRating: Int = 0,
    // Sort keys.
    val playCount: Long = 0,
    val playDate: Long? = null,
    val createdAt: Long? = null,
    val starredAt: Long? = null,
    // Display.
    val albumCount: Int = 0,
)
