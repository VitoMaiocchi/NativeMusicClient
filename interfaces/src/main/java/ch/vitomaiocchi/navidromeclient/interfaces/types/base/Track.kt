package ch.vitomaiocchi.navidromeclient.interfaces.types.base

import kotlin.time.Duration

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val albumId: String,
    val userRating: Int,
    val duration: Duration,
    val offline: Boolean //true if audio is available offline
)
