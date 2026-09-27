package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// Navidrome's native rows carry no cover-art id; synthesize the stable
// `mf-`/`al-`/`ar-` ids described in README 11.

internal fun NavidromeSongDto.toTrack(): Track = Track(
    id = id,
    title = title ?: path?.substringAfterLast('/') ?: id,
    artist = artist ?: albumArtist ?: participants?.artist?.firstOrNull()?.name ?: "",
    coverArt = "mf-$id",
    artistId = artistId ?: albumArtistId ?: participants?.artist?.firstOrNull()?.id ?: "",
    albumId = albumId ?: "",
    userRating = rating ?: 0,
    duration = (duration ?: 0.0).toLong().seconds,
)

internal fun NavidromeAlbumDto.toAlbum(): Album = Album(
    id = id,
    name = name ?: album ?: id,
    artist = artist ?: albumArtist ?: "",
    coverArt = "al-$id",
    artistId = artistId ?: albumArtistId ?: "",
    userRating = rating ?: 0,
)

internal fun NavidromeArtistDto.toArtist(): Artist = Artist(
    id = id,
    name = name ?: id,
    coverArt = "ar-$id",
)
