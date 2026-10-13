package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.LibSearchResult

// Domain rows -> public rows. The public rows are the smaller, app-facing shape;
// the domain rows never leave this tree.

internal fun LibTrack.toApi(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    coverArt = coverArt,
    artistId = artistId,
    albumId = albumId,
    userRating = userRating,
    duration = duration,
    // Nothing tracks on-disk audio yet, so every row is reported as stream-only.
    offline = false,
)

internal fun LibAlbum.toApi(): Album = Album(
    id = id,
    name = name,
    artist = artist,
    coverArt = coverArt,
    artistId = artistId,
    userRating = userRating,
)

internal fun LibArtist.toApi(): Artist = Artist(id = id, name = name, coverArt = coverArt)

internal fun LibPlaylist.toApi(): Playlist = Playlist(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    duration = duration,
)

internal fun LibSearchResult.toApi(): SearchResult = when (this) {
    is LibSearchResult.TrackResult -> SearchResult.TrackResult(track)
    is LibSearchResult.AlbumResult -> SearchResult.AlbumResult(album)
    is LibSearchResult.ArtistResult -> SearchResult.ArtistResult(artist)
    is LibSearchResult.PlaylistResult -> SearchResult.PlaylistResult(playlist)
}
