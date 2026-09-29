package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.toEpochMillis
import kotlin.time.Duration.Companion.seconds

// Navidrome's native rows carry no cover-art id; synthesize the stable
// `mf-`/`al-`/`ar-` ids described in README 11.

/** Best-effort display artist for a song, falling back through participants. */
private fun NavidromeSongDto.displayArtist(): String =
    artist ?: albumArtist ?: participants?.get("artist")?.firstOrNull()?.name ?: ""

/** Best-effort artist id for a song, falling back through participants. */
private fun NavidromeSongDto.displayArtistId(): String =
    artistId ?: albumArtistId ?: participants?.get("artist")?.firstOrNull()?.id ?: ""

internal fun NavidromeSongDto.toTrack(): LibTrack = LibTrack(
    id = id,
    title = title ?: path?.substringAfterLast('/') ?: id,
    artist = displayArtist(),
    coverArt = "mf-$id",
    artistId = displayArtistId(),
    albumId = albumId ?: "",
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

internal fun NavidromeAlbumDto.toAlbum(): LibAlbum = LibAlbum(
    id = id,
    name = name ?: id,
    artist = albumArtist ?: "",
    coverArt = "al-$id",
    artistId = albumArtistId ?: "",
    userRating = rating ?: 0,
    playCount = playCount ?: 0,
    playDate = playDate.toEpochMillis(),
    createdAt = createdAt.toEpochMillis(),
    starredAt = starredAt.toEpochMillis(),
    songCount = songCount ?: 0,
    year = maxYear ?: minYear,
)

internal fun NavidromeArtistDto.toArtist(): LibArtist = LibArtist(
    id = id ?: "",
    name = name ?: id ?: "",
    coverArt = "ar-$id",
    userRating = rating ?: 0,
    playCount = playCount ?: 0,
    playDate = playDate.toEpochMillis(),
    createdAt = createdAt.toEpochMillis(),
    starredAt = starredAt.toEpochMillis(),
    albumCount = albumCount ?: 0,
)
