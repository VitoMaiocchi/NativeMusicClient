/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The MediaSources implementation over Coil. It loads cover art for every media type and builds the audio source for a track, caching images on disk.
*/

package ch.vitomaiocchi.navidromeclient.mediaSources

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.MediaSources
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

const val DEFAULT_DISK_CACHE_BYTES: Long = 1024L * 1024 * 1024

private const val PlaylistCoverPixels = 1024

private const val CACHE_DIRECTORY = "image_cache"
private const val TAG = "MediaSources"

internal typealias CoverLoader = suspend (url: String, size: Int) -> Bitmap?

class CoilMediaSources internal constructor(
    private val context: Context,
    private val coverArtUrl: (coverArtId: String, size: Int) -> String,
    private val streamUrl: (trackId: String) -> String,
    private val loader: CoverLoader,
) : MediaSources {

    private val offlineCacheSizes = MutableStateFlow<List<Pair<AbstractList<*>, Int>>>(emptyList())

    constructor(
        context: Context,
        coverArtUrl: (coverArtId: String, size: Int) -> String,
        streamUrl: (trackId: String) -> String,
        diskCacheBytes: Long = DEFAULT_DISK_CACHE_BYTES,
    ) : this(
        context = context.applicationContext,
        coverArtUrl = coverArtUrl,
        streamUrl = streamUrl,
        loader = coilCoverLoader(context.applicationContext, diskCacheBytes),
    )

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> = flow {
        emit(CoverArt.Loading)
        val coverArt = item.coverArt
        if (coverArt.isBlank()) {
            emit(CoverArt.Missing)
            return@flow
        }
        val pixels = when (item) {
            is Playlist -> PlaylistCoverPixels
            else -> size
        }.coerceAtLeast(1)
        val bitmap = loader(coverArtUrl(coverArt, pixels), pixels)
        emit(if (bitmap == null) CoverArt.Missing else CoverArt.Ready(bitmap))
    }

    override fun audioSource(track: Track): AudioSource = AudioSource.Network(streamUrl(track.id))

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) {
        offlineCacheSizes.value = sizes
    }

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        offlineCacheSizes.map { sizes -> sizes.map { (list, _) -> Triple(list, 0, 0) } }

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        flowOf(Triple(null, 0, 0))

    override fun isAvailableOffline(track: Track): Boolean = false
}

private fun coilCoverLoader(context: Context, diskCacheBytes: Long): CoverLoader {
    val loader = ImageLoader.Builder(context)
        .diskCache {
            DiskCache.Builder()
                .directory(context.filesDir.resolve(CACHE_DIRECTORY))
                .maxSizeBytes(diskCacheBytes)
                .build()
        }
        .build()
    return { url, size ->
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(size, size)
            .allowHardware(false)
            .build()
        val result = loader.execute(request)
        if (result is SuccessResult) {
            runCatching { result.image.toBitmap() }
                .onFailure { Log.w(TAG, "cover (${size}px) unreadable: ${it.javaClass.simpleName}") }
                .getOrNull()
        } else {
            val cause = (result as? ErrorResult)?.throwable
            Log.w(TAG, "cover (${size}px) failed: ${cause?.javaClass?.simpleName ?: "unknown"}")
            null
        }
    }
}
