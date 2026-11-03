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
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.MediaSources
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.actions.Actions
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.Complex
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.simple.Simple
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.ConnectivityMonitor
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration

class MediaRepositoryImpl(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
    private val sources: MediaSources,
    private val offlineUpdates: Flow<Unit> = emptyFlow(),
    networkChanges: Flow<Unit>? = null,
) : MediaLibrary {

    private val cache = MemoryCache()
    private val complex = Complex(remote, local, cache) { track -> sources.isAvailableOffline(track.toApi()) }
    private val simple = Simple(remote, local, cache) { track -> sources.isAvailableOffline(track.toApi()) }
    private val actions = Actions(remote, local)
    private val monitor = ConnectivityMonitor(remote, changes = networkChanges)
    private val offlineFlags = ConcurrentHashMap<String, Boolean>()

    private val sharedOffline: StateFlow<Boolean> = monitor.offline
        .stateIn(cache.scope, SharingStarted.WhileSubscribed(OFFLINE_KEEP_ALIVE_MS), false)

    override fun offline(): Flow<Boolean> = sharedOffline

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> =
        (when (list) {
            is TrackList -> complex.tracks(list)
            is AlbumList -> complex.albums(list)
            is ArtistList -> complex.artists(list)
            PlaylistList -> complex.playlists()
        } as Flow<LazyList<T>>).withCurrentOfflineList()

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getItem(id: String): Flow<T?> =
        (simple.item<MediaItem>(id) as Flow<T?>).withCurrentOfflineItem()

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

    private fun <T : MediaItem> Flow<LazyList<T>>.withCurrentOfflineList(): Flow<LazyList<T>> = channelFlow {
        val latest = MutableStateFlow<LazyList<T>?>(null)
        val updates = launch {
            offlineUpdates.collect {
                offlineFlags.clear()
                latest.value?.let { send(it.withCurrentOfflineList()) }
            }
        }
        try {
            this@withCurrentOfflineList.collect {
                latest.value = it
                send(it.withCurrentOfflineList())
            }
        } finally {
            updates.cancel()
        }
    }

    private fun <T : MediaItem> Flow<T?>.withCurrentOfflineItem(): Flow<T?> = channelFlow {
        val latest = MutableStateFlow<ItemValue<T?>?>(null)
        val updates = launch {
            offlineUpdates.collect {
                offlineFlags.clear()
                latest.value?.let { send(it.value?.withCurrentOfflineFlag()) }
            }
        }
        try {
            this@withCurrentOfflineItem.collect {
                latest.value = ItemValue(it)
                send(it?.withCurrentOfflineFlag())
            }
        } finally {
            updates.cancel()
        }
    }

    private fun <T : MediaItem> LazyList<T>.withCurrentOfflineList(): LazyList<T> = object : LazyList<T> {
        override val size: Int get() = this@withCurrentOfflineList.size

        override fun get(index: Int): Entry<T> {
            val entry = this@withCurrentOfflineList[index]
            return object : Entry<T> {
                override fun peek(): T? = entry.peek()?.withCurrentOfflineFlag()

                override fun observe(): Flow<T?> = channelFlow {
                    val latest = MutableStateFlow<ItemValue<T?>?>(entry.peek()?.let(::ItemValue))
                    val updates = launch {
                        offlineUpdates.collect {
                            offlineFlags.clear()
                            latest.value?.let { send(it.value?.withCurrentOfflineFlag()) }
                        }
                    }
                    try {
                        entry.observe().collect {
                            latest.value = ItemValue(it)
                            send(it?.withCurrentOfflineFlag())
                        }
                    } finally {
                        updates.cancel()
                    }
                }
            }
        }

        override fun slice(from: Int, count: Int): LazyList<T> =
            this@withCurrentOfflineList.slice(from, count).withCurrentOfflineList()
    }

    private class ItemValue<T>(val value: T)

    @Suppress("UNCHECKED_CAST")
    private fun <T : MediaItem> T.withCurrentOfflineFlag(): T {
        if (this !is Track) return this
        val available = offlineFlags[id]
            ?: sources.isAvailableOffline(this).also { offlineFlags[id] = it }
        return if (offline == available) this else copy(offline = available) as T
    }

    private companion object {
        const val OFFLINE_KEEP_ALIVE_MS = 5_000L
    }
}
