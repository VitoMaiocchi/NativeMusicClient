package ch.vitomaiocchi.navidromeclient.domain
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val albumId: String,
)