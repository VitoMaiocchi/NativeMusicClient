package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types

/**
 * An album as the mediaLibrary tree knows it: display fields plus one column per
 * [ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType].
 */
data class Album(
    val id: String,
    val name: String,
    val artist: String,
    val artistId: String,
    val coverArt: String,
    val userRating: Int,
    // Sort keys.
    val playCount: Long = 0,
    val playDate: Long? = null,
    val createdAt: Long? = null,
    val starredAt: Long? = null,
    // Display.
    val songCount: Int = 0,
    val year: Int? = null,
)
