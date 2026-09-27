package ch.vitomaiocchi.navidromeclient.domain
data class Album(
    val id: String,
    val name: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val userRating: String,
)