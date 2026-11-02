/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Serializable DTOs for the Navidrome album, artist and genre payloads.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.serialization.Serializable

@Serializable
data class NavidromeGenreDto(
    val id: String? = null,
    val name: String? = null,
    val songCount: Int? = null,
    val albumCount: Int? = null,
)

@Serializable
data class NavidromeArtistStatsDto(
    val songCount: Int? = null,
    val albumCount: Int? = null,
    val size: Long? = null,
)

@Serializable
data class NavidromeAlbumDto(
    val id: String,

    val playCount: Long? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val ratedAt: String? = null,
    val starred: Boolean? = null,
    val starredAt: String? = null,
    val averageRating: Double? = null,

    val libraryId: Int? = null,
    val libraryPath: String? = null,
    val libraryName: String? = null,
    val name: String? = null,
    val albumArtistId: String? = null,
    val albumArtist: String? = null,

    val maxYear: Int? = null,
    val minYear: Int? = null,
    val date: String? = null,
    val maxOriginalYear: Int? = null,
    val minOriginalYear: Int? = null,
    val originalDate: String? = null,
    val releaseDate: String? = null,
    val compilation: Boolean = false,

    val comment: String? = null,
    val songCount: Int? = null,
    val duration: Double? = null,
    val size: Long? = null,
    val discs: Map<String, String>? = null,

    val sortAlbumName: String? = null,
    val sortAlbumArtistName: String? = null,
    val orderAlbumName: String? = null,
    val orderAlbumArtistName: String? = null,
    val catalogNum: String? = null,

    val mbzAlbumId: String? = null,
    val mbzAlbumArtistId: String? = null,
    val mbzAlbumType: String? = null,
    val mbzAlbumComment: String? = null,
    val mbzReleaseGroupId: String? = null,
    val explicitStatus: String? = null,

    val description: String? = null,
    val smallImageUrl: String? = null,
    val mediumImageUrl: String? = null,
    val largeImageUrl: String? = null,
    val externalUrl: String? = null,
    val externalInfoUpdatedAt: String? = null,

    val genre: String? = null,
    val genres: List<NavidromeGenreDto>? = null,
    val tags: Map<String, List<String>>? = null,
    val participants: Map<String, List<NavidromeArtistDto>>? = null,

    val missing: Boolean = false,
    val importedAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class NavidromeArtistDto(
    val id: String? = null,

    val playCount: Long? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val ratedAt: String? = null,
    val starred: Boolean? = null,
    val starredAt: String? = null,
    val averageRating: Double? = null,

    val name: String? = null,
    val sortArtistName: String? = null,
    val orderArtistName: String? = null,
    val mbzArtistId: String? = null,

    val stats: Map<String, NavidromeArtistStatsDto>? = null,
    val size: Long? = null,
    val albumCount: Int? = null,
    val songCount: Int? = null,

    val biography: String? = null,
    val smallImageUrl: String? = null,
    val mediumImageUrl: String? = null,
    val largeImageUrl: String? = null,
    val externalUrl: String? = null,
    val externalInfoUpdatedAt: String? = null,

    val missing: Boolean = false,
    val uploadedImage: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,

    val subRole: String? = null,
)
