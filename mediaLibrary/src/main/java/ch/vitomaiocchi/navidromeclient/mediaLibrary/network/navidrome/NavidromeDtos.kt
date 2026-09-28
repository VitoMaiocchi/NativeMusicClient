package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.serialization.Serializable

/** `model.Genre` — used standalone by `/api/genre` and embedded in songs/albums. */
@Serializable
data class NavidromeGenreDto(
    val id: String? = null,
    val name: String? = null,
    // Not serialised by Navidrome today (json:"-"), kept for forward-compatibility.
    val songCount: Int? = null,
    val albumCount: Int? = null,
)

/** `model.ArtistStats`, one entry per role inside `Artist.stats`. */
@Serializable
data class NavidromeArtistStatsDto(
    val songCount: Int? = null,
    val albumCount: Int? = null,
    val size: Long? = null,
)

/** `model.Album` as returned by `GET /api/album` and `GET /api/album/{id}`. */
@Serializable
data class NavidromeAlbumDto(
    val id: String,

    // Annotations
    val playCount: Long? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val ratedAt: String? = null,
    val starred: Boolean? = null,
    val starredAt: String? = null,
    val averageRating: Double? = null,

    // Library / identity
    val libraryId: Int? = null,
    val libraryPath: String? = null,
    val libraryName: String? = null,
    val name: String? = null,
    val albumArtistId: String? = null,
    val albumArtist: String? = null,

    // Dates / years
    val maxYear: Int? = null,
    val minYear: Int? = null,
    val date: String? = null,
    val maxOriginalYear: Int? = null,
    val minOriginalYear: Int? = null,
    val originalDate: String? = null,
    val releaseDate: String? = null,
    val compilation: Boolean = false,

    // Aggregate stats
    val comment: String? = null,
    val songCount: Int? = null,
    val duration: Double? = null,
    val size: Long? = null,
    val discs: Map<String, String>? = null,

    // Sorting helpers
    val sortAlbumName: String? = null,
    val sortAlbumArtistName: String? = null,
    val orderAlbumName: String? = null,
    val orderAlbumArtistName: String? = null,
    val catalogNum: String? = null,

    // MusicBrainz
    val mbzAlbumId: String? = null,
    val mbzAlbumArtistId: String? = null,
    val mbzAlbumType: String? = null,
    val mbzAlbumComment: String? = null,
    val mbzReleaseGroupId: String? = null,
    val explicitStatus: String? = null,

    // External metadata
    val description: String? = null,
    val smallImageUrl: String? = null,
    val mediumImageUrl: String? = null,
    val largeImageUrl: String? = null,
    val externalUrl: String? = null,
    val externalInfoUpdatedAt: String? = null,

    // Genres / tags / participants
    val genre: String? = null,
    val genres: List<NavidromeGenreDto>? = null,
    val tags: Map<String, List<String>>? = null,
    val participants: Map<String, List<NavidromeArtistDto>>? = null,

    // State
    val missing: Boolean = false,
    val importedAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

/**
 * `model.Artist`. Also reused for `model.Participant` (an embedded Artist plus a
 * `subRole`), which is why [subRole] lives here.
 */
@Serializable
data class NavidromeArtistDto(
    val id: String? = null,

    // Annotations
    val playCount: Long? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val ratedAt: String? = null,
    val starred: Boolean? = null,
    val starredAt: String? = null,
    val averageRating: Double? = null,

    // Tag-based data
    val name: String? = null,
    val sortArtistName: String? = null,
    val orderArtistName: String? = null,
    val mbzArtistId: String? = null,

    // Calculated from files
    val stats: Map<String, NavidromeArtistStatsDto>? = null,
    val size: Long? = null,
    val albumCount: Int? = null,
    val songCount: Int? = null,

    // External metadata
    val biography: String? = null,
    val smallImageUrl: String? = null,
    val mediumImageUrl: String? = null,
    val largeImageUrl: String? = null,
    val externalUrl: String? = null,
    val externalInfoUpdatedAt: String? = null,

    // State
    val missing: Boolean = false,
    val uploadedImage: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,

    // model.Participant only
    val subRole: String? = null,
)
