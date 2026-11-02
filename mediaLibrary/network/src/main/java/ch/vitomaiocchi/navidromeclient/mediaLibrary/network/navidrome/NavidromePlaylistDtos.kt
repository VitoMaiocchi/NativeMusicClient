/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Serializable DTOs for the Navidrome playlist payloads.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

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
    val rules: JsonElement? = null,
    val evaluatedAt: String? = null,
    val tracks: List<NavidromeSongDto>? = null,
)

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
