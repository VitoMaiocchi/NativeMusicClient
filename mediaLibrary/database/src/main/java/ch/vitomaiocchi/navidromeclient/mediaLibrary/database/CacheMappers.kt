package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Track
import kotlin.time.Duration.Companion.milliseconds

// Domain <-> cache mapping. Durations are stored as milliseconds because SQLite
// has no Duration; timestamps are already epoch millis so they sort in SQL.

internal fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    artistId = artistId,
    albumId = albumId,
    coverArt = coverArt,
    userRating = userRating,
    durationMs = duration.inWholeMilliseconds,
    playCount = playCount,
    playDate = playDate,
    createdAt = createdAt,
    starredAt = starredAt,
    trackNumber = trackNumber,
    discNumber = discNumber,
    year = year,
    size = size,
)

internal fun TrackEntity.toDomain(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    artistId = artistId,
    albumId = albumId,
    coverArt = coverArt,
    userRating = userRating,
    duration = durationMs.milliseconds,
    playCount = playCount,
    playDate = playDate,
    createdAt = createdAt,
    starredAt = starredAt,
    trackNumber = trackNumber,
    discNumber = discNumber,
    year = year,
    size = size,
)

internal fun Album.toEntity(): AlbumEntity = AlbumEntity(
    id = id,
    name = name,
    artist = artist,
    artistId = artistId,
    coverArt = coverArt,
    userRating = userRating,
    playCount = playCount,
    playDate = playDate,
    createdAt = createdAt,
    starredAt = starredAt,
    songCount = songCount,
    year = year,
)

internal fun AlbumEntity.toDomain(): Album = Album(
    id = id,
    name = name,
    artist = artist,
    artistId = artistId,
    coverArt = coverArt,
    userRating = userRating,
    playCount = playCount,
    playDate = playDate,
    createdAt = createdAt,
    starredAt = starredAt,
    songCount = songCount,
    year = year,
)

internal fun Artist.toEntity(): ArtistEntity = ArtistEntity(
    id = id,
    name = name,
    coverArt = coverArt,
    userRating = userRating,
    playCount = playCount,
    playDate = playDate,
    createdAt = createdAt,
    starredAt = starredAt,
    albumCount = albumCount,
)

internal fun ArtistEntity.toDomain(): Artist = Artist(
    id = id,
    name = name,
    coverArt = coverArt,
    userRating = userRating,
    playCount = playCount,
    playDate = playDate,
    createdAt = createdAt,
    starredAt = starredAt,
    albumCount = albumCount,
)

internal fun Playlist.toEntity(): PlaylistEntity = PlaylistEntity(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    durationMs = duration.inWholeMilliseconds,
    createdAt = createdAt,
    updatedAt = updatedAt,
    ownerName = ownerName,
)

internal fun PlaylistEntity.toDomain(): Playlist = Playlist(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    duration = durationMs.milliseconds,
    createdAt = createdAt,
    updatedAt = updatedAt,
    ownerName = ownerName,
)
