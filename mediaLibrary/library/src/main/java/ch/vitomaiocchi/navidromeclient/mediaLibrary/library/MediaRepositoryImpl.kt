/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The MediaLibrary implementation. It composes the remote, local and media-source seams and exposes reads, writes, offline state and cache configuration.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.MediaSources
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.actions.Actions
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.Complex
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.simple.Simple
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.ConnectivityMonitor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.time.Duration

class MediaRepositoryImpl(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val sources: MediaSources,
) : MediaLibrary {

    private val cache = MemoryCache()
    private val complex = Complex(remote, local, cache)
    private val simple = Simple(remote, local, cache)
    private val actions = Actions(remote, local)
    private val monitor = ConnectivityMonitor(remote)

    override fun offline(): Flow<Boolean> = monitor.offline

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> = when (list) {
        is TrackList -> complex.tracks(list)
        is AlbumList -> complex.albums(list)
        is ArtistList -> complex.artists(list)
        PlaylistList -> complex.playlists()
    } as Flow<LazyList<T>>

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getItem(id: String): Flow<T?> =
        simple.item<MediaItem>(id) as Flow<T?>

    override suspend fun setRating(item: MediaItem, rating: Int) = actions.setRating(item.id, rating)

    override suspend fun setStarred(item: MediaItem, starred: Boolean) = actions.setStarred(item.id, starred)

    override suspend fun scrobble(track: Track, timestamp: Duration) =
        actions.scrobble(track.id, timestamp)

    override fun <T : MediaItem> refresh(list: AbstractList<T>) {
        cache.scope.launch {
            when (list) {
                is TrackList -> complex.refreshTracks(list)
                is AlbumList -> complex.refreshAlbums(list)
                is ArtistList -> complex.refreshArtists(list)
                PlaylistList -> complex.refreshPlaylists()
            }
        }
    }

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> = sources.coverArt(item, size)

    override fun audioSource(track: Track): AudioSource = sources.audioSource(track)

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) =
        sources.setOfflineCacheSize(sizes, globalMax)

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        sources.getOfflineCacheSize()

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        sources.currentlyDownloading()
}
