/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The single-row half of the MediaLibrary implementation. It reads tracks, albums, artists and playlists by id through simple memory caches.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.simple

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album as ApiAlbum
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist as ApiArtist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist as ApiPlaylist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track as ApiTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.SimpleMemory
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal class Simple(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val cache: MemoryCache,
    private val isOffline: (LibTrack) -> Boolean = { false },
) {

    private val kindCache = ConcurrentHashMap<String, ItemKind>()

    @Suppress("UNCHECKED_CAST")
    fun <T : MediaItem> item(id: String): Flow<T?> = flow {
        val row: Flow<MediaItem?> = when (kindCache[id] ?: (knownKind(id) ?: wireKind(id))) {
            ItemKind.Track -> track(id)
            ItemKind.Album -> album(id)
            ItemKind.Artist -> artist(id)
            ItemKind.Playlist -> playlist(id)
            null -> flowOf(null)
        }
        emitAll(row.map { it as T? })
    }

    private fun remember(id: String, kind: ItemKind): ItemKind {
        if (kindCache.size >= KIND_CACHE_LIMIT) kindCache.clear()
        kindCache[id] = kind
        return kind
    }

    private suspend fun knownKind(id: String): ItemKind? = when {
        local.track(id) != null -> remember(id, ItemKind.Track)
        local.album(id) != null -> remember(id, ItemKind.Album)
        local.artist(id) != null -> remember(id, ItemKind.Artist)
        local.playlist(id) != null -> remember(id, ItemKind.Playlist)
        else -> null
    }

    private suspend fun wireKind(id: String): ItemKind? = when {
        trackMemory(id).wire()?.isNotEmpty() == true -> remember(id, ItemKind.Track)
        albumMemory(id).wire()?.isNotEmpty() == true -> remember(id, ItemKind.Album)
        artistMemory(id).wire()?.isNotEmpty() == true -> remember(id, ItemKind.Artist)
        playlistMemory(id).wire()?.isNotEmpty() == true -> remember(id, ItemKind.Playlist)
        else -> null
    }

    fun track(id: String): Flow<ApiTrack?> =
        trackMemory(id).flow().map { rows ->
            rows.firstOrNull()?.let { row -> row.toApi(isOffline(row)) }
        }

    private fun trackMemory(id: String): SimpleMemory<LibTrack> =
        cache.simple(
            key = "track:$id",
            local = { listOfNotNull(local.track(id)) },
            remote = { listOfNotNull(remote.track(id)) },
            store = { local.updateTracks(it) },
        )

    fun album(id: String): Flow<ApiAlbum?> =
        albumMemory(id).flow().map { rows -> rows.firstOrNull()?.toApi() }

    private fun albumMemory(id: String): SimpleMemory<LibAlbum> {
        var children: List<LibTrack> = emptyList()
        return cache.simple(
            key = "album-row:$id",
            local = { listOfNotNull(local.album(id)) },
            remote = { listOfNotNull(remote.album(id).also { children = it.tracks }.album) },
            onRemote = { local.updateTracks(children) },
            store = { rows -> rows.forEach { local.updateAlbum(it) } },
        )
    }

    fun artist(id: String): Flow<ApiArtist?> =
        artistMemory(id).flow().map { rows -> rows.firstOrNull()?.toApi() }

    private fun artistMemory(id: String): SimpleMemory<LibArtist> {
        var children: List<LibAlbum> = emptyList()
        return cache.simple(
            key = "artist-row:$id",
            local = { listOfNotNull(local.artist(id)) },
            remote = { listOfNotNull(remote.artist(id).also { children = it.albums }.artist) },
            onRemote = { local.updateAlbums(children) },
            store = { rows -> rows.forEach { local.updateArtist(it) } },
        )
    }

    fun playlist(id: String): Flow<ApiPlaylist?> =
        playlistMemory(id).flow().map { rows -> rows.firstOrNull()?.toApi() }

    private fun playlistMemory(id: String): SimpleMemory<LibPlaylist> {
        var row: LibPlaylist? = null
        var children: List<LibTrack> = emptyList()
        return cache.simple(
            key = "playlist-row:$id",
            local = { listOfNotNull(local.playlist(id)) },
            remote = {
                listOfNotNull(remote.playlist(id).also { row = it.playlist; children = it.tracks }.playlist)
            },
            onRemote = { row?.let { local.updatePlaylistContent(it, children) } },
            store = {},
        )
    }
}

private enum class ItemKind { Track, Album, Artist, Playlist }

private const val KIND_CACHE_LIMIT = 1_024
