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
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

internal class DummyMediaLibrary(private val cacheDir: File? = null) : MediaLibrary {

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

    override fun audioSource(track: Track): AudioSource =
        tonePath?.let { AudioSource.File(it) } ?: AudioSource.Failed

    private val tonePath: String? by lazy { cacheDir?.let(::writeTone) }

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) {
        cacheConfig.value = sizes
    }

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        flowOf(cacheConfig.value.map { Triple(it.first, 0, 0) })

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> = flowOf(Triple(null, 0, 0))

    private fun writeTone(dir: File): String {
        dir.mkdirs()
        val file = File(dir, "dummy-tone.wav")
        if (file.length() > 0) return file.absolutePath
        val rate = 22050
        val samples = rate * ToneSeconds
        val data = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        var phase = 0.0
        val step = rate / 4
        for (i in 0 until samples) {
            val position = i % step
            val envelope = if (position < step / 4) {
                position.toDouble() / (step / 4)
            } else {
                1.0 - (position - step / 4).toDouble() / (step * 3 / 4)
            }
            val note = Notes[(i / step) % Notes.size]
            phase += 2.0 * PI * 220.0 * 2.0.pow(note / 12.0) / rate
            if (phase > 2.0 * PI) phase -= 2.0 * PI
            val value = (sin(phase) * 0.18 + sin(phase * 2.0) * 0.06) * envelope * Short.MAX_VALUE
            data.putShort(value.toInt().toShort())
        }
        val pcm = data.array()
        DataOutputStream(FileOutputStream(file).buffered()).use { out ->
            out.writeBytes("RIFF")
            out.writeIntLe(36 + pcm.size)
            out.writeBytes("WAVE")
            out.writeBytes("fmt ")
            out.writeIntLe(16)
            out.writeShortLe(1)
            out.writeShortLe(1)
            out.writeIntLe(rate)
            out.writeIntLe(rate * 2)
            out.writeShortLe(2)
            out.writeShortLe(16)
            out.writeBytes("data")
            out.writeIntLe(pcm.size)
            out.write(pcm)
        }
        return file.absolutePath
    }

    private fun DataOutputStream.writeIntLe(value: Int) {
        write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array())
    }

    private fun DataOutputStream.writeShortLe(value: Int) {
        write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(value.toShort()).array())
    }

    private companion object {
        const val PrewarmCovers = 24

        const val ToneSeconds = 20

        val Notes = intArrayOf(0, 3, 5, 7, 10, 12, 10, 7)
    }
}
