package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import kotlin.time.Duration.Companion.seconds

// Navidrome's native rows carry no cover-art id; synthesize the stable
// `mf-`/`al-`/`ar-` ids described in README 11.

/** Best-effort display artist for a song, falling back through participants. */
private fun NavidromeSongDto.displayArtist(): String =
    artist ?: albumArtist ?: participants?.get("artist")?.firstOrNull()?.name ?: ""

/** Best-effort artist id for a song, falling back through participants. */
private fun NavidromeSongDto.displayArtistId(): String =
    artistId ?: albumArtistId ?: participants?.get("artist")?.firstOrNull()?.id ?: ""

internal fun NavidromeSongDto.toTrack(): Track = Track(
    id = id,
    title = title ?: path?.substringAfterLast('/') ?: id,
    artist = displayArtist(),
    coverArt = "mf-$id",
    artistId = displayArtistId(),
    albumId = albumId ?: "",
    userRating = rating ?: 0,
    duration = (duration ?: 0.0).toLong().seconds,
)

internal fun NavidromeAlbumDto.toAlbum(): Album = Album(
    id = id,
    name = name ?: id,
    artist = albumArtist ?: "",
    coverArt = "al-$id",
    artistId = albumArtistId ?: "",
    userRating = rating ?: 0,
)

internal fun NavidromeArtistDto.toArtist(): Artist = Artist(
    id = id ?: "",
    name = name ?: id ?: "",
    coverArt = "ar-$id",
)
