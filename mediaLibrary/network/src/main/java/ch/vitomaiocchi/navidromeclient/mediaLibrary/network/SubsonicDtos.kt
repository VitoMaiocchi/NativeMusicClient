/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Defines the serializable Subsonic JSON response DTOs used by the network module.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class SubsonicEnvelope(
    @SerialName("subsonic-response") val response: SubsonicResponse = SubsonicResponse(),
)

@Serializable
internal data class SubsonicResponse(
    val status: String = "ok",
    val error: SubsonicError? = null,
    val song: SubsonicSongDto? = null,
    val album: SubsonicAlbumDto? = null,
    val artist: SubsonicArtistDto? = null,
    val playlist: SubsonicPlaylistDto? = null,
    val playlists: SubsonicPlaylistsDto? = null,
    val starred2: SubsonicStarredDto? = null,
)

@Serializable
internal data class SubsonicError(
    val code: Int = 0,
    val message: String = "",
)

@Serializable
internal data class SubsonicSongDto(
    val id: String = "",
    val title: String? = null,
    val albumId: String? = null,
    val artist: String? = null,
    val artistId: String? = null,
    val track: Int? = null,
    val year: Int? = null,
    val coverArt: String? = null,
    val size: Long? = null,
    val duration: Int? = null,
    val playCount: Int? = null,
    val played: String? = null,
    val discNumber: Int? = null,
    val created: String? = null,
    val starred: String? = null,
    val userRating: Int? = null,
)

@Serializable
internal data class SubsonicAlbumDto(
    val id: String = "",
    val name: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val artistId: String? = null,
    val coverArt: String? = null,
    val songCount: Int? = null,
    val playCount: Int? = null,
    val played: String? = null,
    val created: String? = null,
    val starred: String? = null,
    val year: Int? = null,
    val userRating: Int? = null,
    val song: List<SubsonicSongDto> = emptyList(),
)

@Serializable
internal data class SubsonicArtistDto(
    val id: String = "",
    val name: String? = null,
    val coverArt: String? = null,
    val albumCount: Int? = null,
    val playCount: Long? = null,
    val played: String? = null,
    val created: String? = null,
    val starred: String? = null,
    val userRating: Int? = null,
    val album: List<SubsonicAlbumDto> = emptyList(),
)

@Serializable
internal data class SubsonicPlaylistDto(
    val id: String = "",
    val name: String? = null,
    val owner: String? = null,
    val songCount: Int? = null,
    val duration: Int? = null,
    val created: String? = null,
    val changed: String? = null,
    val coverArt: String? = null,
    val entry: List<SubsonicSongDto> = emptyList(),
)

@Serializable
internal data class SubsonicPlaylistsDto(
    val playlist: List<SubsonicPlaylistDto> = emptyList(),
)

@Serializable
internal data class SubsonicStarredDto(
    val artist: List<SubsonicArtistDto> = emptyList(),
    val album: List<SubsonicAlbumDto> = emptyList(),
    val song: List<SubsonicSongDto> = emptyList(),
)
