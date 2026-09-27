package ch.vitomaiocchi.navidromeclient.interfaces.types

import kotlin.time.Duration

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val coverArt: String,
    val artistId: String,
    val albumId: String,
    val userRating: Int,
    /** Length of the track, so a list row can show it without asking the player. */
    val duration: Duration,
)