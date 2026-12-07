/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Defines the serializable native Navidrome DTOs needed for login and paged song, album and artist lists.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import kotlinx.serialization.Serializable

@Serializable
internal data class NavidromeCredentialsDto(
    val username: String,
    val password: String,
)

@Serializable
internal data class NavidromeAuthDto(
    val token: String? = null,
)

@Serializable
internal data class NavidromeSongDto(
    val id: String = "",
    val title: String? = null,
    val artist: String? = null,
    val artistId: String? = null,
    val albumArtist: String? = null,
    val albumArtistId: String? = null,
    val albumId: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val year: Int? = null,
    val size: Long? = null,
    val duration: Double? = null,
    val playCount: Long? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val starredAt: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class NavidromeAlbumDto(
    val id: String = "",
    val name: String? = null,
    val albumArtist: String? = null,
    val albumArtistId: String? = null,
    val maxYear: Int? = null,
    val minYear: Int? = null,
    val songCount: Int? = null,
    val playCount: Long? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val starredAt: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class NavidromeArtistDto(
    val id: String = "",
    val name: String? = null,
    val albumCount: Int? = null,
    val playCount: Long? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val starredAt: String? = null,
    val createdAt: String? = null,
)
