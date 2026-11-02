/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Resolves a TrackList into the paged request the library should read. Library lists page over the wire, while album and playlist details are spread over pages from a single call.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.tracklist

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.PagedMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage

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
                if (offset > 0) null
                else remote.album(albumId).let { RemotePage(it.tracks, it.tracks.size) }
            },
            storeLocal = { local.updateTracks(it) },
            detail = true,
        )

    private fun playlist(playlistId: String): PagedMemory<LibTrack> {
        var fetched: LibPlaylist? = null
        return cache.paged(
            key = "playlist:$playlistId",
            localPage = { offset, size ->
                local.getTracks(TrackList.Playlist(playlistId), offset, size)
            },
            localSize = { local.getTracksSize(TrackList.Playlist(playlistId)) },
            remotePage = { offset, _ ->
                if (offset > 0) null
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
