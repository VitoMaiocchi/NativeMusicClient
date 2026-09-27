package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal fun SubsonicSongDto.toTrack(): Track = Track(
    id = id,
    title = title ?: path?.substringAfterLast('/') ?: id,
    artist = artist ?: albumArtists.firstOrNull()?.name ?: artists.firstOrNull()?.name ?: "",
    coverArt = coverArt ?: albumId ?: id,
    artistId = artistId ?: albumArtists.firstOrNull()?.id ?: artists.firstOrNull()?.id ?: "",
    albumId = albumId ?: "",
    userRating = userRating ?: 0,
    duration = (duration ?: 0).seconds,
)

internal fun SubsonicAlbumDto.toAlbum(): Album = Album(
    id = id,
    name = name.ifEmpty { title ?: album ?: id },
    artist = artist ?: artists.firstOrNull()?.name ?: "",
    coverArt = coverArt ?: id,
    artistId = artistId ?: artists.firstOrNull()?.id ?: "",
    userRating = userRating ?: 0,
)

internal fun SubsonicArtistDto.toArtist(): Artist = Artist(
    id = id,
    name = name.ifEmpty { id },
    coverArt = coverArt ?: id,
)

internal fun SubsonicPlaylistDto.toPlaylist(): Playlist = Playlist(
    id = id,
    name = name,
    coverArt = coverArt ?: id,
    songCount = songCount,
    duration = duration.toLong().seconds,
)
