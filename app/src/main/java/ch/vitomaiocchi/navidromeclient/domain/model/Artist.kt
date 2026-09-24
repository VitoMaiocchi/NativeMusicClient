package ch.vitomaiocchi.navidromeclient.domain.model

data class Artist(
    val id: String,
    val name: String,
    val coverArt: String,
    val albums: List<Album>,
)