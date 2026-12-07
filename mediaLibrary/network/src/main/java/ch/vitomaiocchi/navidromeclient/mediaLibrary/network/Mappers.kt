/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Maps Subsonic and Navidrome DTOs into the LibTrack, LibAlbum, LibArtist and LibPlaylist row types.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.time.Duration.Companion.seconds

internal fun SubsonicSongDto.toLibTrack(): LibTrack = LibTrack(
    id = id,
    title = title ?: id,
    artist = artist.orEmpty(),
    artistId = artistId.orEmpty(),
    albumId = albumId.orEmpty(),
    coverArt = coverArt?.takeIf { it.isNotBlank() } ?: albumId ?: id,
    userRating = userRating ?: 0,
    duration = (duration ?: 0).seconds,
    playCount = (playCount ?: 0).toLong(),
    playDate = played.toEpochMillis(),
    createdAt = created.toEpochMillis(),
    starredAt = starred.toEpochMillis(),
    trackNumber = track,
    discNumber = discNumber,
    year = year,
    size = size,
)

internal fun SubsonicAlbumDto.toLibAlbum(): LibAlbum = LibAlbum(
    id = id,
    name = name ?: title ?: id,
    artist = artist.orEmpty(),
    artistId = artistId.orEmpty(),
    coverArt = coverArt?.takeIf { it.isNotBlank() } ?: id,
    userRating = userRating ?: 0,
    playCount = (playCount ?: 0).toLong(),
    playDate = played.toEpochMillis(),
    createdAt = created.toEpochMillis(),
    starredAt = starred.toEpochMillis(),
    songCount = songCount ?: 0,
    year = year,
)

internal fun SubsonicArtistDto.toLibArtist(): LibArtist = LibArtist(
    id = id,
    name = name ?: id,
    coverArt = coverArt?.takeIf { it.isNotBlank() } ?: id,
    userRating = userRating ?: 0,
    playCount = playCount ?: 0,
    playDate = played.toEpochMillis(),
    createdAt = created.toEpochMillis(),
    starredAt = starred.toEpochMillis(),
    albumCount = albumCount ?: 0,
)

internal fun SubsonicPlaylistDto.toLibPlaylist(): LibPlaylist = LibPlaylist(
    id = id,
    name = name ?: id,
    coverArt = coverArt?.takeIf { it.isNotBlank() } ?: id,
    songCount = songCount ?: 0,
    duration = (duration ?: 0).seconds,
    createdAt = created.toEpochMillis(),
    updatedAt = changed.toEpochMillis(),
    ownerName = owner.orEmpty(),
)

internal fun NavidromeSongDto.toLibTrack(): LibTrack = LibTrack(
    id = id,
    title = title ?: id,
    artist = artist ?: albumArtist.orEmpty(),
    artistId = artistId ?: albumArtistId.orEmpty(),
    albumId = albumId.orEmpty(),
    coverArt = "mf-$id",
    userRating = rating ?: 0,
    duration = (duration ?: 0.0).toLong().seconds,
    playCount = playCount ?: 0,
    playDate = playDate.toEpochMillis(),
    createdAt = createdAt.toEpochMillis(),
    starredAt = starredAt.toEpochMillis(),
    trackNumber = trackNumber,
    discNumber = discNumber,
    year = year,
    size = size,
)

internal fun NavidromeAlbumDto.toLibAlbum(): LibAlbum = LibAlbum(
    id = id,
    name = name ?: id,
    artist = albumArtist.orEmpty(),
    artistId = albumArtistId.orEmpty(),
    coverArt = "al-$id",
    userRating = rating ?: 0,
    playCount = playCount ?: 0,
    playDate = playDate.toEpochMillis(),
    createdAt = createdAt.toEpochMillis(),
    starredAt = starredAt.toEpochMillis(),
    songCount = songCount ?: 0,
    year = maxYear ?: minYear,
)

internal fun NavidromeArtistDto.toLibArtist(): LibArtist = LibArtist(
    id = id,
    name = name ?: id,
    coverArt = "ar-$id",
    userRating = rating ?: 0,
    playCount = playCount ?: 0,
    playDate = playDate.toEpochMillis(),
    createdAt = createdAt.toEpochMillis(),
    starredAt = starredAt.toEpochMillis(),
    albumCount = albumCount ?: 0,
)

internal fun String?.toEpochMillis(): Long? {
    val text = this?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching { Instant.parse(text) }
        .recoverCatching { OffsetDateTime.parse(text).toInstant() }
        .getOrNull()
        ?.toEpochMilli()
}
