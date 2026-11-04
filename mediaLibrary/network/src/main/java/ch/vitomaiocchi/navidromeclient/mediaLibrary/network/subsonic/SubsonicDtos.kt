/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Serializable DTOs for the Subsonic XML responses.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic
import com.fleeksoft.ksoup.nodes.Element

data class SubsonicSongDto(
    val id: String,
    val title: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val artist: String? = null,
    val artistId: String? = null,
    val track: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val coverArt: String? = null,
    val size: Long? = null,
    val contentType: String? = null,
    val suffix: String? = null,
    val duration: Int? = null,
    val bitRate: Int? = null,
    val path: String? = null,
    val playCount: Int? = null,
    val played: String? = null,
    val discNumber: Int? = null,
    val created: String? = null,
    val starred: String? = null,
    val userRating: Int? = null,
    val averageRating: Double? = null,
    val isDir: Boolean = false,
    val type: String? = null,
    val artists: List<ArtistRefDto> = emptyList(),
    val albumArtists: List<ArtistRefDto> = emptyList(),
)

data class ArtistRefDto(val id: String? = null, val name: String? = null)

data class SubsonicAlbumDto(
    val id: String,
    val name: String,
    val title: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val artistId: String? = null,
    val coverArt: String? = null,
    val songCount: Int? = null,
    val duration: Int? = null,
    val playCount: Int? = null,
    val played: String? = null,
    val created: String? = null,
    val starred: String? = null,
    val year: Int? = null,
    val genre: String? = null,
    val userRating: Int? = null,
    val averageRating: Double? = null,
    val isDir: Boolean = false,
    val songs: List<SubsonicSongDto> = emptyList(),
    val artists: List<ArtistRefDto> = emptyList(),
)

data class SubsonicPlaylistDto(
    val id: String,
    val name: String,
    val comment: String? = null,
    val owner: String? = null,
    val public: Boolean = false,
    val songCount: Int = 0,
    val duration: Int = 0,
    val created: String? = null,
    val changed: String? = null,
    val coverArt: String? = null,
    val entries: List<SubsonicSongDto> = emptyList(),
)

data class SubsonicArtistDto(
    val id: String,
    val name: String,
    val coverArt: String? = null,
    val albumCount: Int? = null,
    val artistImageUrl: String? = null,
    val starred: String? = null,
    val userRating: Int? = null,
    val averageRating: Double? = null,
    val roles: List<String> = emptyList(),
    val albums: List<SubsonicAlbumDto> = emptyList(),
)

fun Element.toArtistRef(): ArtistRefDto = ArtistRefDto(
    id = attr("id").ifEmpty { null },
    name = attr("name").ifEmpty { null },
)

fun Element.toSong(): SubsonicSongDto = SubsonicSongDto(
    id = attr("id"),
    title = attr("title").ifEmpty { null },
    album = attr("album").ifEmpty { null },
    albumId = attr("albumId").ifEmpty { null },
    artist = attr("artist").ifEmpty { null },
    artistId = attr("artistId").ifEmpty { null },
    track = attr("track").toIntOrNull(),
    year = attr("year").toIntOrNull(),
    genre = attr("genre").ifEmpty { null },
    coverArt = attr("coverArt").ifEmpty { null },
    size = attr("size").toLongOrNull(),
    contentType = attr("contentType").ifEmpty { null },
    suffix = attr("suffix").ifEmpty { null },
    duration = attr("duration").toIntOrNull(),
    bitRate = attr("bitRate").toIntOrNull(),
    path = attr("path").ifEmpty { null },
    playCount = attr("playCount").toIntOrNull(),
    played = attr("played").ifEmpty { null },
    discNumber = attr("discNumber").toIntOrNull(),
    created = attr("created").ifEmpty { null },
    starred = attr("starred").ifEmpty { null },
    userRating = attr("userRating").toIntOrNull(),
    averageRating = attr("averageRating").toDoubleOrNull(),
    isDir = attr("isDir") == "true",
    type = attr("type").ifEmpty { null },
    artists = select("artists artist").map { it.toArtistRef() },
    albumArtists = select("albumArtists artist").map { it.toArtistRef() },
)

fun Element.toAlbum(): SubsonicAlbumDto = SubsonicAlbumDto(
    id = attr("id"),
    name = attr("name").ifEmpty { attr("title") },
    title = attr("title").ifEmpty { null },
    album = attr("album").ifEmpty { null },
    artist = attr("artist").ifEmpty { null },
    artistId = attr("artistId").ifEmpty { null },
    coverArt = attr("coverArt").ifEmpty { null },
    songCount = attr("songCount").toIntOrNull(),
    duration = attr("duration").toIntOrNull(),
    playCount = attr("playCount").toIntOrNull(),
    played = attr("played").ifEmpty { null },
    created = attr("created").ifEmpty { null },
    starred = attr("starred").ifEmpty { null },
    year = attr("year").toIntOrNull(),
    genre = attr("genre").ifEmpty { null },
    userRating = attr("userRating").toIntOrNull(),
    averageRating = attr("averageRating").toDoubleOrNull(),
    isDir = attr("isDir") == "true",
    songs = select("song").map { it.toSong() },
    artists = select("artists artist").map { it.toArtistRef() },
)

fun Element.toPlaylist(): SubsonicPlaylistDto = SubsonicPlaylistDto(
    id = attr("id"),
    name = attr("name"),
    comment = attr("comment").ifEmpty { null },
    owner = attr("owner").ifEmpty { null },
    public = attr("public") == "true",
    songCount = attr("songCount").toIntOrNull() ?: 0,
    duration = attr("duration").toIntOrNull() ?: 0,
    created = attr("created").ifEmpty { null },
    changed = attr("changed").ifEmpty { null },
    coverArt = attr("coverArt").ifEmpty { null },
)

fun Element.toArtist(): SubsonicArtistDto = SubsonicArtistDto(
    id = attr("id"),
    name = attr("name"),
    coverArt = attr("coverArt").ifEmpty { null },
    albumCount = attr("albumCount").toIntOrNull(),
    artistImageUrl = attr("artistImageUrl").ifEmpty { null },
    starred = attr("starred").ifEmpty { null },
    userRating = attr("userRating").toIntOrNull(),
    averageRating = attr("averageRating").toDoubleOrNull(),
    roles = select("role").map { it.text() },
    albums = select("album").map { it.toAlbum() },
)

data class SubsonicStarredDto(
    val artists: List<SubsonicArtistDto> = emptyList(),
    val albums: List<SubsonicAlbumDto> = emptyList(),
    val songs: List<SubsonicSongDto> = emptyList(),
)

data class SubsonicSearchDto(
    val artists: List<SubsonicArtistDto> = emptyList(),
    val albums: List<SubsonicAlbumDto> = emptyList(),
    val songs: List<SubsonicSongDto> = emptyList(),
)
