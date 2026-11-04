/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
MediaLibrary that serves the in-memory dummy catalog and generated cover art instantly.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlin.time.Duration

internal class DummyMediaLibrary : MediaLibrary {

    internal val catalog = DummyCatalog()

    private val covers = DummyCovers()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val offlineState = MutableStateFlow(false)
    private val cacheConfig = MutableStateFlow<List<Pair<AbstractList<*>, Int>>>(emptyList())

    init {
        scope.launch {
            catalog.albums.take(PrewarmCovers).forEach { covers.cover(it.coverArt) }
            catalog.playlists.forEach { covers.cover(it.coverArt) }
        }
    }

    override fun offline(): Flow<Boolean> = offlineState

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> {
        val items: List<MediaItem> = when (list) {
            is TrackList -> catalog.tracksOf(list)
            is AlbumList -> catalog.albumsOf(list)
            is ArtistList -> catalog.artistsOf(list)
            PlaylistList -> catalog.playlists
        }
        return flowOf(DummyLazyList(items as List<T>))
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : MediaItem> getItem(id: String): Flow<T?> = flowOf(catalog.item(id) as? T)

    override fun <T : MediaItem> refresh(list: AbstractList<T>) = Unit

    override suspend fun scrobble(track: Track, timestamp: Duration) = Unit

    override suspend fun setRating(item: MediaItem, rating: Int) = Unit

    override suspend fun setStarred(item: MediaItem, starred: Boolean) = Unit

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> {
        covers.peek(item.coverArt)?.let { return flowOf(CoverArt.Ready(it)) }
        return flow {
            emit(CoverArt.Ready(covers.cover(item.coverArt)))
        }.flowOn(Dispatchers.Default)
    }

    override fun audioSource(track: Track): AudioSource = AudioSource.Failed

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) {
        cacheConfig.value = sizes
    }

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        flowOf(cacheConfig.value.map { Triple(it.first, 0, 0) })

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> = flowOf(Triple(null, 0, 0))

    private companion object {
        const val PrewarmCovers = 24
    }
}
