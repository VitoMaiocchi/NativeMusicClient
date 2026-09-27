package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome
import kotlinx.serialization.Serializable

@Serializable
data class NavidromeAlbumDto(
    val id: String,
    val name: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val artistId: String? = null,
    val albumArtist: String? = null,
    val albumArtistId: String? = null,
    val songCount: Int? = null,
    val duration: Double? = null,
    val playCount: Int? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val averageRating: Double? = null,
    val starred: Boolean? = null,
    val starredAt: String? = null,
    val createdAt: String? = null,
    val year: Int? = null,
    val genre: String? = null,
)

@Serializable
data class NavidromeArtistDto(
    val id: String,
    val name: String? = null,
    val albumCount: Int? = null,
    val songCount: Int? = null,
    val playCount: Int? = null,
    val playDate: String? = null,
    val rating: Int? = null,
    val averageRating: Double? = null,
    val starred: Boolean? = null,
    val starredAt: String? = null,
    val createdAt: String? = null,
)
