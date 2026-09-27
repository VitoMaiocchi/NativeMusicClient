package ch.vitomaiocchi.navidromeclient.interfaces.types
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val albumId: String,
    val userRating: Int,
)