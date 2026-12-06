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
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.actions.Actions
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.MemoryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.Complex
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.EntryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cover.CoverPipeline
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.simple.Simple
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.ConnectivityMonitor
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.lastOrNull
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
    private val offlineFlags = OfflineFlags()
    private val complex = Complex(remote, local, cache) { track -> sources.isAvailableOffline(track.toApi()) }
    private val simple = Simple(remote, local, cache) { track -> sources.isAvailableOffline(track.toApi()) }
    private val actions = Actions(remote, local)
    private val monitor = ConnectivityMonitor(remote, changes = networkChanges)

    private val covers = CoverPipeline(
        maxConcurrent = COVER_CONCURRENCY,
        cacheBytes = COVER_CACHE_BYTES,
    ) { item, size -> sources.coverArt(item, size).lastOrNull() ?: CoverArt.Missing }

    private val sharedOffline: StateFlow<Boolean> = monitor.offline
        .stateIn(cache.scope, SharingStarted.WhileSubscribed(OFFLINE_KEEP_ALIVE_MS), false)

    override fun offline(): Flow<Boolean> = sharedOffline

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> {
        val rows = when (list) {
            is TrackList -> complex.tracks(list)
            is AlbumList -> complex.albums(list)
            is ArtistList -> complex.artists(list)
            PlaylistList -> complex.playlists()
        } as Flow<LazyList<T>>
        return if (list is TrackList) rows.withCurrentOfflineList() else rows
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getItem(id: String): Flow<T?> =
        (simple.item<MediaItem>(id) as Flow<T?>).withCurrentOfflineItem()

    override suspend fun setRating(item: MediaItem, rating: Int) = actions.setRating(item, rating)

    override suspend fun setStarred(item: MediaItem, starred: Boolean) = actions.setStarred(item, starred)

    override suspend fun scrobble(track: Track, timestamp: Duration) =
        actions.scrobble(track.id, timestamp)

    override fun <T : MediaItem> refresh(list: AbstractList<T>) {
        cache.scope.launch {
            runCatching {
                when (list) {
                    is TrackList -> complex.refreshTracks(list)
                    is AlbumList -> complex.refreshAlbums(list)
                    is ArtistList -> complex.refreshArtists(list)
                    PlaylistList -> complex.refreshPlaylists()
                }
            }
        }
    }

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> =
        if (item.coverArt.isBlank()) sources.coverArt(item, size)
        else covers.stream(item, size)

    override fun audioSource(track: Track): AudioSource = sources.audioSource(track)

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) =
        sources.setOfflineCacheSize(sizes, globalMax)

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        sources.getOfflineCacheSize()

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        sources.currentlyDownloading()

    private fun <T : MediaItem> Flow<LazyList<T>>.withCurrentOfflineList(): Flow<LazyList<T>> = channelFlow {
        val latest = MutableStateFlow<LazyList<T>?>(null)
        val updates = launch(start = CoroutineStart.UNDISPATCHED) {
            offlineUpdates.collect {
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
        var updates: Job? = null
        try {
            this@withCurrentOfflineItem.collect { value ->
                if (updates == null && value is Track) {
                    updates = launch(start = CoroutineStart.UNDISPATCHED) {
                        offlineUpdates.collect { send(value.withCurrentOfflineFlag()) }
                    }
                }
                send(value?.withCurrentOfflineFlag())
            }
        } finally {
            updates?.cancel()
        }
    }

    private val offlineLock = Any()
    private val offlineWrapped = java.util.IdentityHashMap<LazyList<*>, LazyList<*>>()

    @Suppress("UNCHECKED_CAST")
    private fun <T : MediaItem> LazyList<T>.withCurrentOfflineList(): LazyList<T> =
        synchronized(offlineLock) {
            offlineWrapped[this] ?: OfflineLazyList(this).also {
                if (offlineWrapped.size >= OFFLINE_LIST_CACHE) offlineWrapped.clear()
                offlineWrapped[this] = it
            }
        } as LazyList<T>

    private inner class OfflineLazyList<T : MediaItem>(
        private val delegate: LazyList<T>,
    ) : LazyList<T> {

        private val entries = EntryCache<Entry<T>>()

        override val size: Int get() = delegate.size

        override fun get(index: Int): Entry<T> {
            require(index in 0 until delegate.size) { "index $index out of bounds (size ${delegate.size})" }
            return entries.get(index) { OfflineEntry(delegate[index]) }
        }

        override fun slice(from: Int, count: Int): LazyList<T> {
            val start = from.coerceIn(0, size)
            val length = count.coerceAtLeast(0).coerceAtMost(size - start)
            if (start == 0 && length == size) return this
            return OfflineLazyList(delegate.slice(start, length))
        }
    }

    private inner class OfflineEntry<T : MediaItem>(
        private val delegate: Entry<T>,
    ) : Entry<T> {

        override fun peek(): T? = delegate.peek()?.withKnownOfflineFlag()

        override fun observe(): Flow<T?> = channelFlow {
            var updates: Job? = null
            try {
                delegate.observe().collect { value ->
                    if (updates == null && value is Track) {
                        updates = launch(start = CoroutineStart.UNDISPATCHED) {
                            offlineUpdates.collect {
                                val known = delegate.peek() ?: return@collect
                                send(known.withCurrentOfflineFlag())
                            }
                        }
                    }
                    send(value?.withCurrentOfflineFlag())
                }
            } finally {
                updates?.cancel()
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : MediaItem> T.withCurrentOfflineFlag(): T {
        if (this !is Track) return this
        val available = sources.isAvailableOffline(this)
        offlineFlags.record(id, available)
        return if (offline == available) this else copy(offline = available) as T
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : MediaItem> T.withKnownOfflineFlag(): T {
        if (this !is Track) return this
        val available = offlineFlags.known(id) ?: return this
        return if (offline == available) this else copy(offline = available) as T
    }

    private class OfflineFlags {

        private val known = ConcurrentHashMap<String, Boolean>()

        fun known(id: String): Boolean? = known[id]

        fun record(id: String, available: Boolean) {
            if (known.size >= OFFLINE_FLAG_CACHE) known.clear()
            known[id] = available
        }
    }

    private companion object {
        const val OFFLINE_KEEP_ALIVE_MS = 5_000L
        const val COVER_CONCURRENCY = 8
        const val COVER_CACHE_BYTES = 32 * 1024 * 1024
        const val OFFLINE_LIST_CACHE = 16
        const val OFFLINE_FLAG_CACHE = 1024
    }
}
