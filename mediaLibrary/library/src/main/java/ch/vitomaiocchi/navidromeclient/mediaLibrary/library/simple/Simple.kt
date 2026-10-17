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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * The single-row half of [MediaLibrary][ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary]:
 * one entity read by its id, each one page of memory filled from disk and from the
 * wire together.
 *
 * An album or an artist detail call carries more than the row it names - a
 * tracklist, an albums list - and that part is written straight to disk, which is
 * what makes an offline read of the list possible.
 */
internal class Simple(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val cache: MemoryCache,
) {

    /**
     * The row an id names, whichever of the four kinds it is.
     *
     * The public read names a type as well as an id, but an id does not say which
     * kind it belongs to - the four share one namespace - and the type parameter is
     * not something the call can see once it is inside here. The disk often can say,
     * though: a row lives in exactly one of the four tables. When no table holds it,
     * the wire settles it. Either way the read then goes through the one memory that
     * kind owns, exactly as a read of a known kind would.
     */
    @Suppress("UNCHECKED_CAST")
    fun <T : MediaItem> item(id: String): Flow<T?> = flow {
        val row: Flow<MediaItem?> = when (knownKind(id) ?: wireKind(id)) {
            ItemKind.Track -> track(id)
            ItemKind.Album -> album(id)
            ItemKind.Artist -> artist(id)
            ItemKind.Playlist -> playlist(id)
            null -> flowOf(null)
        }
        emitAll(row.map { it as T? })
    }

    /** Which table holds [id]; null when none of them does. */
    private suspend fun knownKind(id: String): ItemKind? = when {
        local.track(id) != null -> ItemKind.Track
        local.album(id) != null -> ItemKind.Album
        local.artist(id) != null -> ItemKind.Artist
        local.playlist(id) != null -> ItemKind.Playlist
        else -> null
    }

    /**
     * Which kind the wire holds [id] as, for an id no table holds. Each kind is
     * asked in turn, on the memory that owns it, so the call the answer costs is the
     * same one that fills the cache and writes the detail through. Only the wire's
     * own answer counts - the page the disk filled first is empty and would name a
     * kind the id does not belong to.
     */
    private suspend fun wireKind(id: String): ItemKind? = when {
        trackMemory(id).wire()?.isNotEmpty() == true -> ItemKind.Track
        albumMemory(id).wire()?.isNotEmpty() == true -> ItemKind.Album
        artistMemory(id).wire()?.isNotEmpty() == true -> ItemKind.Artist
        playlistMemory(id).wire()?.isNotEmpty() == true -> ItemKind.Playlist
        else -> null
    }

    fun track(id: String): Flow<ApiTrack?> =
        trackMemory(id).flow().map { rows -> rows.firstOrNull()?.toApi() }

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
        // The detail call yields the album and its tracklist together. Only the
        // album row is cached; the tracklist is written straight to disk, which is
        // what makes an offline album read possible. That write must happen even
        // when the row is one an albums list already cached, so it rides [onRemote].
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
        // As above: the artist row is cached, the albums the call carries are not.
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
        // The playlist and its entries arrive together; the entries are rewritten
        // on every answered call so a cached row cannot hide a stale tracklist.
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

/** The four kinds an id can name, in the order they are looked up. */
private enum class ItemKind { Track, Album, Artist, Playlist }
