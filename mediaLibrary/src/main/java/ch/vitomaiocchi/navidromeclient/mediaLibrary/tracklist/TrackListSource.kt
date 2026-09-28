package ch.vitomaiocchi.navidromeclient.mediaLibrary.tracklist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.Page

/** A [TrackList] resolved into something the loader can page through. */
internal sealed interface TrackListSource {
    val key: String
    suspend fun page(offset: Int, size: Int): Page<Track>
}

internal class LibraryTrackListSource(
    private val backend: BackendAPI,
    private val sortType: SortType,
    private val sortOrder: SortOrder,
) : TrackListSource {
    override val key: String = "library:$sortType:$sortOrder"
    override suspend fun page(offset: Int, size: Int): Page<Track> =
        backend.songsPage(sortType, sortOrder, offset, size)
}

/** Album tracklists come from a single Subsonic call, so page 0 holds everything. */
internal class AlbumTrackListSource(
    private val backend: BackendAPI,
    private val albumId: String,
) : TrackListSource {
    override val key: String = "album:$albumId"
    override suspend fun page(offset: Int, size: Int): Page<Track> {
        if (offset > 0) return Page(emptyList(), null)
        val detail = backend.album(albumId)
        return Page(detail.tracks, detail.tracks.size)
    }
}

internal class PlaylistTrackListSource(
    private val backend: BackendAPI,
    private val playlistId: String,
) : TrackListSource {
    override val key: String = "playlist:$playlistId"
    override suspend fun page(offset: Int, size: Int): Page<Track> {
        if (offset > 0) return Page(emptyList(), null)
        val detail = backend.playlist(playlistId)
        return Page(detail.tracks, detail.tracks.size)
    }
}
