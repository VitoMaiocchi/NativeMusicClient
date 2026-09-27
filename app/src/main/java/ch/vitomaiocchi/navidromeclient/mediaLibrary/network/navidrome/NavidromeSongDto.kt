package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome
import kotlinx.serialization.Serializable

@Serializable
data class NavidromeSongDto(
    // --- identity ---
    val id: String,
    val title: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val artist: String? = null,
    val artistId: String? = null,
    val albumArtist: String? = null,
    val albumArtistId: String? = null,

    // --- cover art ---
    val hasCoverArt: Boolean = false,

    // --- playback / ratings (useful for sorts later) ---
    val playCount: Int? = null,
    val playDate: String? = null,          // ISO-8601, keep as String in DTO
    val rating: Int? = null,
    val ratedAt: String? = null,
    val averageRating: Int? = null,
    val starred: Boolean? = null,
    val starredAt: String? = null,
    val bookmarkPosition: Int? = null,

    // --- track metadata ---
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val year: Int? = null,
    val date: String? = null,
    val originalYear: Int? = null,
    val releaseYear: Int? = null,
    val compilation: Boolean? = null,
    val genre: String? = null,
    val explicitStatus: String? = null,

    // --- file / stream info ---
    val path: String? = null,
    val size: Long? = null,
    val suffix: String? = null,            // "mp3", "flac"
    val duration: Double? = null,          // seconds (fractional)
    val bitRate: Int? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val codec: String? = null,

    // --- library info ---
    val libraryId: Int? = null,
    val libraryPath: String? = null,
    val libraryName: String? = null,
    val folderId: String? = null,
    val missing: Boolean = false,

    // --- sort helpers (pre-normalized by Navidrome) ---
    val orderTitle: String? = null,
    val orderAlbumName: String? = null,
    val orderArtistName: String? = null,
    val orderAlbumArtistName: String? = null,

    // --- participants (artists w/ ids) ---
    val participants: ParticipantsDto? = null,

    // --- replaygain / misc (currently null in your response) ---
    val lyrics: String? = null,
    val rgAlbumGain: Double? = null,
    val rgAlbumPeak: Double? = null,
    val rgTrackGain: Double? = null,
    val rgTrackPeak: Double? = null,

    // --- timestamps ---
    val birthTime: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class ParticipantsDto(
    val albumartist: List<ParticipantDto> = emptyList(),
    val artist: List<ParticipantDto> = emptyList(),
)

@Serializable
data class ParticipantDto(
    val id: String? = null,
    val name: String? = null,
    val missing: Boolean = false,
)