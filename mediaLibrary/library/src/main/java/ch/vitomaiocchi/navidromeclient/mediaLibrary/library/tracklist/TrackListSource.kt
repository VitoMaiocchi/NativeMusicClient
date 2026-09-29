package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.tracklist

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack

/** A `TrackList` resolved into something the loader can page through. */
sealed interface TrackListSource {
    val key: String
    suspend fun page(offset: Int, size: Int): Page<LibTrack>
}

class LibraryTrackListSource(
    private val remote: RemoteLibrary,
    private val sortType: SortType,
    private val sortOrder: SortOrder,
) : TrackListSource {
    override val key: String = "library:$sortType:$sortOrder"
    override suspend fun page(offset: Int, size: Int): Page<LibTrack> =
        remote.tracksPage(sortType, sortOrder, offset, size)
}

/** Album tracklists come from a single server call, so page 0 holds everything. */
class AlbumTrackListSource(
    private val remote: RemoteLibrary,
    private val albumId: String,
) : TrackListSource {
    override val key: String = "album:$albumId"
    override suspend fun page(offset: Int, size: Int): Page<LibTrack> {
        if (offset > 0) return Page(emptyList(), null)
        val detail = remote.album(albumId)
        return Page(detail.tracks, detail.tracks.size)
    }
}

class PlaylistTrackListSource(
    private val remote: RemoteLibrary,
    private val playlistId: String,
) : TrackListSource {
    override val key: String = "playlist:$playlistId"
    override suspend fun page(offset: Int, size: Int): Page<LibTrack> {
        if (offset > 0) return Page(emptyList(), null)
        val detail = remote.playlist(playlistId)
        return Page(detail.tracks, detail.tracks.size)
    }
}
