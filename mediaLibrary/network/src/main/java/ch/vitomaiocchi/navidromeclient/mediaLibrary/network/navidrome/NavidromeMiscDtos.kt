/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Serializable DTOs for the Navidrome tag, radio and other miscellaneous payloads.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class NavidromeTagDto(
    val id: String? = null,
    val tagName: String? = null,
    val tagValue: String? = null,
    val albumCount: Int? = null,
    val songCount: Int? = null,
)

@Serializable
data class NavidromeRadioDto(
    val id: String? = null,
    val streamUrl: String? = null,
    val name: String? = null,
    val homePageUrl: String? = null,
    val uploadedImage: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class NavidromeShareDto(
    val id: String? = null,
    val userId: String? = null,
    val username: String? = null,
    val description: String? = null,
    val downloadable: Boolean = false,
    val expiresAt: String? = null,
    val lastVisitedAt: String? = null,
    val resourceIds: String? = null,
    val resourceType: String? = null,
    val contents: String? = null,
    val format: String? = null,
    val maxBitRate: Int? = null,
    val visitCount: Int? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val tracks: List<NavidromeSongDto>? = null,
    val albums: List<NavidromeAlbumDto>? = null,
)

@Serializable
data class NavidromePlayerDto(
    val userName: String? = null,
    val id: String? = null,
    val name: String? = null,
    val userAgent: String? = null,
    val userId: String? = null,
    val client: String? = null,
    val ip: String? = null,
    val lastSeen: String? = null,
    val transcodingId: String? = null,
    val maxBitRate: Int? = null,
    val reportRealPath: Boolean = false,
    val scrobbleEnabled: Boolean = false,
)

@Serializable
data class NavidromeTranscodingDto(
    val id: String? = null,
    val name: String? = null,
    val targetFormat: String? = null,
    val command: String? = null,
    val defaultBitRate: Int? = null,
)

@Serializable
data class NavidromePlayQueueDto(
    val id: String? = null,
    val userId: String? = null,
    val current: Int? = null,
    val position: Long? = null,
    val changedBy: String? = null,
    val items: List<NavidromeSongDto>? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class NavidromeUserDto(
    val id: String? = null,
    val userName: String? = null,
    val name: String? = null,
    val email: String? = null,
    val isAdmin: Boolean = false,
    val lastLoginAt: String? = null,
    val lastAccessAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val libraries: List<NavidromeLibraryDto>? = null,
    val password: String? = null,
    val currentPassword: String? = null,
)

@Serializable
data class NavidromeLibraryDto(
    val id: Int? = null,
    val name: String? = null,
    val path: String? = null,
    val remotePath: String? = null,
    val lastScanAt: String? = null,
    val lastScanStartedAt: String? = null,
    val fullScanInProgress: Boolean = false,
    val updatedAt: String? = null,
    val createdAt: String? = null,
    val totalSongs: Int? = null,
    val totalAlbums: Int? = null,
    val totalArtists: Int? = null,
    val totalFolders: Int? = null,
    val totalFiles: Int? = null,
    val totalMissingFiles: Int? = null,
    val totalSize: Long? = null,
    val totalDuration: Double? = null,
    val defaultNewUsers: Boolean = false,
)

@Serializable
data class NavidromePluginDto(
    val id: String? = null,
    val path: String? = null,
    val manifest: String? = null,
    val config: String? = null,
    val users: String? = null,
    val allUsers: Boolean = false,
    val libraries: String? = null,
    val allLibraries: Boolean = false,
    val allowWriteAccess: Boolean = false,
    val enabled: Boolean = false,
    val lastError: String? = null,
    val sha256: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class NavidromeTranslationDto(
    val id: String? = null,
    val name: String? = null,
    val data: String? = null,
)

@Serializable
data class NavidromeKeepAliveDto(
    val response: String? = null,
    val id: String? = null,
)

@Serializable
data class NavidromeInsightsDto(
    val id: String? = null,
    val lastRun: String? = null,
    val success: Boolean = false,
)

@Serializable
data class NavidromeConfigDto(
    val id: String? = null,
    val configFile: String? = null,
    val config: JsonObject? = null,
)

@Serializable
data class NavidromeAuthDto(
    val id: String? = null,
    val name: String? = null,
    val username: String? = null,
    val isAdmin: Boolean = false,
    val avatar: String? = null,
    val subsonicSalt: String? = null,
    val subsonicToken: String? = null,
    val token: String? = null,
)

@Serializable
data class NavidromeMutationDto(
    val id: String? = null,
    val ids: List<String>? = null,
    val added: Int? = null,
    val status: String? = null,
)

@Serializable
data class NavidromeCredentialsDto(
    val username: String,
    val password: String,
)

@Serializable
data class NavidromePluginUpdateDto(
    val config: String? = null,
    val users: String? = null,
    val allUsers: Boolean? = null,
    val libraries: String? = null,
    val allLibraries: Boolean? = null,
    val allowWriteAccess: Boolean? = null,
    val enabled: Boolean? = null,
)

@Serializable
data class NavidromeInspectDto(
    val file: String? = null,
    val rawTags: Map<String, List<String>> = emptyMap(),
    val mappedTags: NavidromeSongDto? = null,
)
