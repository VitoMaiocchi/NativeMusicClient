package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.toEpochMillis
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
    playCount = (playCount ?: 0).toLong(),
    createdAt = created.toEpochMillis(),
    starredAt = starred.toEpochMillis(),
    trackNumber = track,
    discNumber = discNumber,
    year = year,
    size = size,
)

internal fun SubsonicAlbumDto.toAlbum(): Album = Album(
    id = id,
    name = name.ifEmpty { title ?: album ?: id },
    artist = artist ?: artists.firstOrNull()?.name ?: "",
    coverArt = coverArt ?: id,
    artistId = artistId ?: artists.firstOrNull()?.id ?: "",
    userRating = userRating ?: 0,
    playCount = (playCount ?: 0).toLong(),
    createdAt = created.toEpochMillis(),
    starredAt = starred.toEpochMillis(),
    songCount = songCount ?: 0,
    year = year,
)

internal fun SubsonicArtistDto.toArtist(): Artist = Artist(
    id = id,
    name = name.ifEmpty { id },
    coverArt = coverArt ?: id,
    userRating = userRating ?: 0,
    starredAt = starred.toEpochMillis(),
    albumCount = albumCount ?: 0,
)

internal fun SubsonicPlaylistDto.toPlaylist(): Playlist = Playlist(
    id = id,
    name = name,
    coverArt = coverArt ?: id,
    songCount = songCount,
    duration = duration.toLong().seconds,
    createdAt = created.toEpochMillis(),
    updatedAt = changed.toEpochMillis(),
    ownerName = owner ?: "",
)
