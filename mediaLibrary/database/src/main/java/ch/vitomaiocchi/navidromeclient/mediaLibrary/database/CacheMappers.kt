package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import kotlin.time.Duration.Companion.milliseconds

// Domain <-> cache mapping. Durations are stored as milliseconds because SQLite
// has no Duration; timestamps are already epoch millis so they sort in SQL.

internal fun LibTrack.toEntity(): TrackEntity = TrackEntity(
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

internal fun TrackEntity.toDomain(): LibTrack = LibTrack(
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

internal fun LibAlbum.toEntity(): AlbumEntity = AlbumEntity(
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

internal fun AlbumEntity.toDomain(): LibAlbum = LibAlbum(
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

internal fun LibArtist.toEntity(): ArtistEntity = ArtistEntity(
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

internal fun ArtistEntity.toDomain(): LibArtist = LibArtist(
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

internal fun LibPlaylist.toEntity(): PlaylistEntity = PlaylistEntity(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    durationMs = duration.inWholeMilliseconds,
    createdAt = createdAt,
    updatedAt = updatedAt,
    ownerName = ownerName,
)

internal fun PlaylistEntity.toDomain(): LibPlaylist = LibPlaylist(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    duration = durationMs.milliseconds,
    createdAt = createdAt,
    updatedAt = updatedAt,
    ownerName = ownerName,
)
