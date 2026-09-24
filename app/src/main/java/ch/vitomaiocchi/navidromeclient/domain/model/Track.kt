package ch.vitomaiocchi.navidromeclient.domain.model

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val albumId: String,
)