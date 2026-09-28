package ch.vitomaiocchi.navidromeclient.interfaces.types.base

data class Album(
    val id: String,
    val name: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val userRating: Int,
//    val starred: Boolean,
//    val songCount: Int,
//    val playCount: Int,
//    val dateStarred: Instant?,
//    val dateAdded: Instant, //created in API
//    val dateListened: Instant
)