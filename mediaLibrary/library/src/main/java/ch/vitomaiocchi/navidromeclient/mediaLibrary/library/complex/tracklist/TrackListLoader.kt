package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.tracklist

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.PagedMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage

/**
 * Resolves a [TrackList] into the cached request the library reads it through.
 *
 * A library list is genuinely paged - one wire call per page, query and all. An
 * album or a playlist comes back from a *single* detail call, so its first page is
 * the whole list; the cache still answers it page by page, which is what makes it
 * readable offline.
 */
internal class TrackListLoader(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val cache: MemoryCache,
) {

    fun memory(trackList: TrackList): PagedMemory<LibTrack>? = when (trackList) {
        TrackList.Empty -> null
        is TrackList.Library -> library(trackList)
        is TrackList.Album -> album(trackList.albumId)
        is TrackList.Playlist -> playlist(trackList.playlistId)
    }

    /** The query is part of what names the request, so two queries never share a page. */
    private fun library(trackList: TrackList.Library): PagedMemory<LibTrack> =
        cache.paged(
            key = "library:${trackList.sortType}:${trackList.sortOrder}:${trackList.query}",
            localPage = { offset, size -> local.getTracks(trackList, offset, size) },
            localSize = { local.getTracksSize(trackList) },
            remotePage = { offset, size ->
                remote.tracksPage(trackList.sortType, trackList.sortOrder, trackList.query, offset, size)
                    .let { RemotePage(it.items, it.total) }
            },
            storeLocal = { local.updateTracks(it) },
        )

    private fun album(albumId: String): PagedMemory<LibTrack> =
        cache.paged(
            key = "album:$albumId",
            localPage = { offset, size -> local.getTracks(TrackList.Album(albumId), offset, size) },
            localSize = { local.getTracksSize(TrackList.Album(albumId)) },
            remotePage = { offset, _ ->
                if (offset > 0) null // the detail call answers only for the whole request
                else remote.album(albumId).let { RemotePage(it.tracks, it.tracks.size) }
            },
            storeLocal = { local.updateTracks(it) },
            detail = true,
        )

    private fun playlist(playlistId: String): PagedMemory<LibTrack> {
        // The detail call yields the playlist and its entries together, but the
        // page only carries the entries. Hold the playlist as the page is fetched
        // so the store - which runs right after - can write the membership the
        // offline read needs.
        var fetched: LibPlaylist? = null
        return cache.paged(
            key = "playlist:$playlistId",
            localPage = { offset, size ->
                local.getTracks(TrackList.Playlist(playlistId), offset, size)
            },
            localSize = { local.getTracksSize(TrackList.Playlist(playlistId)) },
            remotePage = { offset, _ ->
                if (offset > 0) null // the detail call answers only for the whole request
                else remote.playlist(playlistId).let {
                    fetched = it.playlist
                    RemotePage(it.tracks, it.tracks.size)
                }
            },
            storeLocal = { tracks ->
                val detail = fetched
                if (detail != null) local.updatePlaylistContent(detail, tracks)
                else local.updateTracks(tracks)
            },
            detail = true,
        )
    }
}
