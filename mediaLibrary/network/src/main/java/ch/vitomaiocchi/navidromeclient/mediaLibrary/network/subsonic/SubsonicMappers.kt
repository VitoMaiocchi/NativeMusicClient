/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Maps Subsonic DTOs to the internal library row types.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.toEpochMillis
import kotlin.time.Duration.Companion.seconds

internal fun SubsonicSongDto.toTrack(): LibTrack = LibTrack(
    id = id,
    title = title ?: path?.substringAfterLast('/') ?: id,
    artist = artist ?: albumArtists.firstOrNull()?.name ?: artists.firstOrNull()?.name ?: "",
    coverArt = coverArt ?: albumId ?: id,
    artistId = artistId ?: albumArtists.firstOrNull()?.id ?: artists.firstOrNull()?.id ?: "",
    albumId = albumId ?: "",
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

internal fun SubsonicAlbumDto.toAlbum(): LibAlbum = LibAlbum(
    id = id,
    name = name.ifEmpty { title ?: album ?: id },
    artist = artist ?: artists.firstOrNull()?.name ?: "",
    coverArt = coverArt ?: id,
    artistId = artistId ?: artists.firstOrNull()?.id ?: "",
    userRating = userRating ?: 0,
    playCount = (playCount ?: 0).toLong(),
    playDate = played.toEpochMillis(),
    createdAt = created.toEpochMillis(),
    starredAt = starred.toEpochMillis(),
    songCount = songCount ?: 0,
    year = year,
)

internal fun SubsonicArtistDto.toArtist(): LibArtist = LibArtist(
    id = id,
    name = name.ifEmpty { id },
    coverArt = coverArt ?: id,
    userRating = userRating ?: 0,
    starredAt = starred.toEpochMillis(),
    albumCount = albumCount ?: 0,
)

internal fun SubsonicPlaylistDto.toPlaylist(): LibPlaylist = LibPlaylist(
    id = id,
    name = name,
    coverArt = coverArt ?: id,
    songCount = songCount,
    duration = duration.toLong().seconds,
    createdAt = created.toEpochMillis(),
    updatedAt = changed.toEpochMillis(),
    ownerName = owner ?: "",
)
