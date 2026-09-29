package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** `model.Tag` from `/api/tag`. */
@Serializable
data class NavidromeTagDto(
    val id: String? = null,
    val tagName: String? = null,
    val tagValue: String? = null,
    val albumCount: Int? = null,
    val songCount: Int? = null,
)

/** `model.Radio` from `/api/radio`. */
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

/** `model.Share` from `/api/share`. */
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

/** `model.Player` from `/api/player`. */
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

/** `model.Transcoding` from `/api/transcoding`. */
@Serializable
data class NavidromeTranscodingDto(
    val id: String? = null,
    val name: String? = null,
    val targetFormat: String? = null,
    val command: String? = null,
    val defaultBitRate: Int? = null,
)

/** `model.PlayQueue` from `/api/queue`. */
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

/** `model.User` from `/api/user`. Admin-only. */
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
    /** Write-only: accepted by POST/PUT. */
    val password: String? = null,
    /** Write-only: required by PUT when changing your own password. */
    val currentPassword: String? = null,
)

/** `model.Library` from `/api/library`. Admin-only. */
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

/** `model.Plugin` from `/api/plugin`. Admin-only. */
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

/** Full-case translation metadata from `/api/translation`. Public. */
@Serializable
data class NavidromeTranslationDto(
    val id: String? = null,
    val name: String? = null,
    val data: String? = null,
)

/** `GET /api/keepalive/` response. */
@Serializable
data class NavidromeKeepAliveDto(
    val response: String? = null,
    val id: String? = null,
)

/** `GET /api/insights/` response. */
@Serializable
data class NavidromeInsightsDto(
    val id: String? = null,
    val lastRun: String? = null,
    val success: Boolean = false,
)

/** `GET /api/config` response (DevUIShowConfig builds only). */
@Serializable
data class NavidromeConfigDto(
    val id: String? = null,
    val configFile: String? = null,
    val config: JsonObject? = null,
)

/** `POST /auth/login` and `POST /auth/createAdmin` response. */
@Serializable
data class NavidromeAuthDto(
    val id: String? = null,
    val name: String? = null,
    val username: String? = null,
    val isAdmin: Boolean = false,
    val avatar: String? = null,
    val subsonicSalt: String? = null,
    val subsonicToken: String? = null,
    /** The bearer token used for every other native call. */
    val token: String? = null,
)

/**
 * Response of the write endpoints. `POST` returns `{"id": ...}`, playlist track
 * mutations return `{"id": ...}`/`{"ids": [...]}`/`{"added": n}` and image
 * uploads return `{"status": "ok"}`.
 */
@Serializable
data class NavidromeMutationDto(
    val id: String? = null,
    val ids: List<String>? = null,
    val added: Int? = null,
    val status: String? = null,
)

/** Body accepted by `POST /auth/login` / `POST /auth/createAdmin`. */
@Serializable
data class NavidromeCredentialsDto(
    val username: String,
    val password: String,
)

/** Body accepted by `GET /api/plugin/{id}` PUT. */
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

/** `core.InspectOutput` from `/api/inspect` (admin, `Inspect.Enabled`). */
@Serializable
data class NavidromeInspectDto(
    val file: String? = null,
    val rawTags: Map<String, List<String>> = emptyMap(),
    val mappedTags: NavidromeSongDto? = null,
)
