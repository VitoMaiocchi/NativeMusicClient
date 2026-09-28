package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** `model.Playlist` as returned by `/api/playlist`. */
@Serializable
data class NavidromePlaylistDto(
    val id: String,
    val name: String? = null,
    val comment: String? = null,
    val duration: Double? = null,
    val size: Long? = null,
    val songCount: Int? = null,
    val ownerName: String? = null,
    val ownerId: String? = null,
    val public: Boolean = false,
    val path: String? = null,
    val sync: Boolean = false,
    val uploadedImage: String? = null,
    val externalImageUrl: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    /** Smart-playlist criteria; opaque because its shape is user-defined. */
    val rules: JsonElement? = null,
    val evaluatedAt: String? = null,
    val tracks: List<NavidromeSongDto>? = null,
)

/**
 * `model.PlaylistTrack`. The server marshals the embedded `MediaFile` inline,
 * so this is not `@Serializable`: [Navidrome] decodes the raw JSON object into a
 * [NavidromeSongDto] and keeps the three playlist-specific columns alongside it.
 */
data class NavidromePlaylistTrackDto(
    val id: String,
    val mediaFileId: String,
    val playlistId: String,
    val mediaFile: NavidromeSongDto,
) {
    val title: String? get() = mediaFile.title
    val album: String? get() = mediaFile.album
    val artist: String? get() = mediaFile.artist
}
