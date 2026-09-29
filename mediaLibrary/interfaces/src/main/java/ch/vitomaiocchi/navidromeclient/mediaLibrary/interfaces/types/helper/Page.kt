package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack

/** A slice of a server-side collection plus the server's own total, if it told us. */
data class Page<T>(
    val items: List<T>,
    val total: Int?,
)

/** One combined search response, split by entity. */
data class SearchPage(
    val tracks: List<LibTrack> = emptyList(),
    val albums: List<LibAlbum> = emptyList(),
    val artists: List<LibArtist> = emptyList(),
)