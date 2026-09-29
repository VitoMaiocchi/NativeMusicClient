package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.serialization.Serializable

/**
 * `model.MediaFile` as returned by `GET /api/song` and `GET /api/song/{id}`.
 *
 * Every field is nullable / defaulted because Navidrome marshals most of the
 * struct with `omitempty`: absent means "not set".
 */
@Serializable
data class NavidromeSongDto(
    val id: String,

    // Annotations (embedded model.Annotations)
    val playCount: Long? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val ratedAt: String? = null,
    val starred: Boolean? = null,
    val starredAt: String? = null,
    val averageRating: Double? = null,

    // Bookmarkable
    val bookmarkPosition: Long? = null,

    // Library / location
    val libraryId: Int? = null,
    val libraryPath: String? = null,
    val libraryName: String? = null,
    val folderId: String? = null,
    val path: String? = null,

    // Names
    val title: String? = null,
    val album: String? = null,
    val artistId: String? = null,
    val artist: String? = null,
    val albumArtistId: String? = null,
    val albumArtist: String? = null,
    val albumId: String? = null,
    val hasCoverArt: Boolean = false,

    // Track / disc
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val discSubtitle: String? = null,

    // Dates
    val year: Int? = null,
    val date: String? = null,
    val originalYear: Int? = null,
    val originalDate: String? = null,
    val releaseYear: Int? = null,
    val releaseDate: String? = null,

    // Technical
    val size: Long? = null,
    val suffix: String? = null,
    val duration: Double? = null,
    val bitRate: Int? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val codec: String? = null,
    val genre: String? = null,
    val genres: List<NavidromeGenreDto>? = null,

    // Sorting helpers
    val sortTitle: String? = null,
    val sortAlbumName: String? = null,
    val sortArtistName: String? = null,
    val sortAlbumArtistName: String? = null,
    val orderTitle: String? = null,
    val orderAlbumName: String? = null,
    val orderArtistName: String? = null,
    val orderAlbumArtistName: String? = null,

    // Flags / text
    val compilation: Boolean = false,
    val comment: String? = null,
    val lyrics: String = "[]",
    val bpm: Int? = null,
    val explicitStatus: String? = null,
    val catalogNum: String? = null,

    // MusicBrainz
    val mbzRecordingID: String? = null,
    val mbzReleaseTrackId: String? = null,
    val mbzAlbumId: String? = null,
    val mbzReleaseGroupId: String? = null,
    val mbzArtistId: String? = null,
    val mbzAlbumArtistId: String? = null,
    val mbzAlbumType: String? = null,
    val mbzAlbumComment: String? = null,

    // ReplayGain
    val rgAlbumGain: Double? = null,
    val rgAlbumPeak: Double? = null,
    val rgTrackGain: Double? = null,
    val rgTrackPeak: Double? = null,

    // Freeform and participants
    val tags: Map<String, List<String>>? = null,
    val participants: Map<String, List<NavidromeArtistDto>>? = null,

    // State / timestamps
    val missing: Boolean = false,
    val birthTime: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)
