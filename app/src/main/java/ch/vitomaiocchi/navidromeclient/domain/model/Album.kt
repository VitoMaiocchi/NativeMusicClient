package ch.vitomaiocchi.navidromeclient.domain.model

data class Album(
    val id: String,
    val name: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val userRating: String,
)