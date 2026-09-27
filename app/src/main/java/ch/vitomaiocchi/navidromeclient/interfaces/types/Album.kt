package ch.vitomaiocchi.navidromeclient.interfaces.types
data class Album(
    val id: String,
    val name: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val userRating: String,
)