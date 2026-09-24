package ch.vitomaiocchi.navidromeclient.domain.model

import kotlin.time.Duration

data class Playlist(
    val id: String,
    val name: String,
    val coverArt: String,
    val songCount: Int,
    val duration: Duration,
)