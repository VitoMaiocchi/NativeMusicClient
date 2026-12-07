package ch.vitomaiocchi.navidromeclient.interfaces.types

import kotlin.time.Duration

sealed interface MediaItem {
    val id: String
    val coverArt: String
}

data class Track(
    override val id: String,
    override val coverArt: String,
    val title: String,
    val artist: String,
    val artistId: String,
    val albumId: String,
    val userRating: Int,
    val duration: Duration,
    val starred: Boolean = false,
): MediaItem

data class Album(
    override val id: String,
    override val coverArt: String,
    val name: String,
    val artist: String,
    val artistId: String,
    val userRating: Int,
    val starred: Boolean = false,
): MediaItem

data class Artist(
    override val id: String,
    override val coverArt: String,
    val name: String,
    val userRating: Int = 0,
    val starred: Boolean = false,
): MediaItem

data class Playlist(
    override val id: String,
    override val coverArt: String,
    val name: String,
    val songCount: Int,
    val duration: Duration,
): MediaItem