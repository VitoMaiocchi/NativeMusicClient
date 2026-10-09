package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.tracklist

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging.PagedCollection
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging.ScopedCollection

/**
 * Resolves a [TrackList] into the [PagedCollection] the library reads it through.
 *
 * A library list is genuinely paged - one call per page. An album or a playlist
 * comes back from a *single* detail call, so its first page is the whole list;
 * the cache still answers it row by row, which is what makes it readable offline.
 */
internal class TrackListLoader(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) {

    fun collection(trackList: TrackList): PagedCollection<LibTrack>? = when (trackList) {
        TrackList.Empty -> null
        is TrackList.Library -> library(trackList.sortType, trackList.sortOrder)
        is TrackList.Album -> album(trackList.albumId)
        is TrackList.Playlist -> playlist(trackList.playlistId)
    }

    private fun library(sortType: SortType, sortOrder: SortOrder) = ScopedCollection(
        key = "library:$sortType:$sortOrder",
        fetchPage = { offset, size -> remote.tracksPage(sortType, sortOrder, offset, size) },
        storePage = { page -> local.updateTracks(page.items) },
        readPage = { offset, size ->
            local.getTracks(TrackList.Library(sortType, sortOrder), offset, size)
        },
        readSize = { local.getTracksSize(TrackList.Library(sortType, sortOrder)) },
    )

    private fun album(albumId: String) = ScopedCollection(
        key = "album:$albumId",
        fetchPage = { offset, _ ->
            if (offset > 0) Page(emptyList(), null)
            else remote.album(albumId).let { Page(it.tracks, it.tracks.size) }
        },
        storePage = { page -> local.updateTracks(page.items) },
        readPage = { offset, size -> local.getTracks(TrackList.Album(albumId), offset, size) },
        readSize = { local.getTracksSize(TrackList.Album(albumId)) },
    )

    private fun playlist(playlistId: String): ScopedCollection<LibTrack> {
        // The detail call yields the playlist and its entries together, but the
        // page only carries the entries. Hold the playlist as the page is fetched
        // so the store - which runs right after, under the same scope lock - can
        // write the membership the offline read needs.
        var fetched: LibPlaylist? = null
        return ScopedCollection(
            key = "playlist:$playlistId",
            fetchPage = { offset, _ ->
                if (offset > 0) Page(emptyList(), null)
                else remote.playlist(playlistId).let {
                    fetched = it.playlist
                    Page(it.tracks, it.tracks.size)
                }
            },
            storePage = { page ->
                val detail = fetched
                if (detail != null) local.updatePlaylistContent(detail, page.items)
                else local.updateTracks(page.items)
            },
            readPage = { offset, size ->
                local.getTracks(TrackList.Playlist(playlistId), offset, size)
            },
            readSize = { local.getTracksSize(TrackList.Playlist(playlistId)) },
        )
    }
}
