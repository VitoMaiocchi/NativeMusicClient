/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack

/** An album together with its tracklist, as one server call returns it. */
data class AlbumDetail(val album: LibAlbum, val tracks: List<LibTrack>)

/** An artist together with its albums, as one server call returns it. */
data class ArtistDetail(val artist: LibArtist, val albums: List<LibAlbum>)

/** A playlist together with its entries, as one server call returns it. */
data class PlaylistDetail(val playlist: LibPlaylist, val tracks: List<LibTrack>)
