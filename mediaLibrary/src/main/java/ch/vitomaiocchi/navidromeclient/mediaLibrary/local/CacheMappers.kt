package ch.vitomaiocchi.navidromeclient.mediaLibrary.local
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

// Wire/domain <-> cache mapping. Durations are stored as milliseconds because
// SQLite has no Duration; every other value is copied verbatim.

internal fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    artistId = artistId,
    albumId = albumId,
    coverArt = coverArt,
    userRating = userRating,
    durationMs = duration.inWholeMilliseconds,
)

internal fun TrackEntity.toDomain(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    coverArt = coverArt,
    artistId = artistId,
    albumId = albumId,
    userRating = userRating,
    duration = durationMs.milliseconds,
)

internal fun Album.toEntity(): AlbumEntity = AlbumEntity(
    id = id,
    name = name,
    artist = artist,
    artistId = artistId,
    coverArt = coverArt,
    userRating = userRating,
)

internal fun AlbumEntity.toDomain(): Album = Album(
    id = id,
    name = name,
    artist = artist,
    coverArt = coverArt,
    artistId = artistId,
    userRating = userRating,
)

internal fun Artist.toEntity(): ArtistEntity = ArtistEntity(
    id = id,
    name = name,
    coverArt = coverArt,
)

internal fun ArtistEntity.toDomain(): Artist = Artist(
    id = id,
    name = name,
    coverArt = coverArt,
)

internal fun Playlist.toEntity(): PlaylistEntity = PlaylistEntity(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    durationMs = duration.inWholeMilliseconds,
)

internal fun PlaylistEntity.toDomain(): Playlist = Playlist(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    duration = durationMs.milliseconds,
)
