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

/** The disk cache cap. Change this constant, or pass `diskCacheBytes` to the constructor. */
const val DEFAULT_DISK_CACHE_BYTES: Long = 1024L * 1024 * 1024 // 1 GiB

/** The one size a playlist cover is asked for, whatever slot it fills. */
private const val PlaylistCoverPixels = 1024

private const val CACHE_DIRECTORY = "image_cache"
private const val TAG = "MediaSources"

/**
 * Loads the pixels behind an URL, or `null` when the request cannot be answered.
 *
 * This is the seam that lets [CoilMediaSources]'s contract be tested on the JVM
 * without a network or a real [ImageLoader].
 */
internal typealias CoverLoader = suspend (url: String, size: Int) -> Bitmap?

/**
 * The real [MediaSources]. Coil owns the memory and disk caches, downsampling,
 * request de-duplication and cancellation; the UI only ever sees a [CoverArt].
 * Audio is not cached here at all: a track is a url the player streams.
 *
 * The urls come from the `RemoteLibrary` seam (passed in as plain functions), so
 * this module never learns the URL scheme and never depends on a protocol. The
 * `:mediaLibrary` composition root builds it with the same remote it hands to the
 * rest of the library.
 *
 * The disk cache sits under [Context.getFilesDir] - not `cacheDir`, which the
 * system may evict at any moment - and is capped at [diskCacheBytes] so caching
 * a large library stays bounded. The cap is a constructor parameter with a
 * default, so it can be changed without editing this file.
 */
class CoilMediaSources internal constructor(
    private val context: Context,
    private val coverArtUrl: (coverArtId: String, size: Int) -> String,
    private val streamUrl: (trackId: String) -> String,
    private val loader: CoverLoader,
) : MediaSources {

    /**
     * Placeholder state for the offline cache. The real downloader does not exist yet, so
     * this only remembers what the UI configured and reports zero progress; it gives the
     * settings screen the same flows it will later read from a real cache.
     */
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

    /**
     * Emits [CoverArt.Loading] and then exactly one result - for every entity, including
     * one with a blank cover id. A cover that cannot be drawn - no id, a failed request,
     * or a decode error - is [CoverArt.Missing], never an exception: the UI collects this
     * flow for the life of a screen, so a failure must not take the screen down with it.
     *
     * A blank id takes no suspension point, so it still emits `Loading` and `Missing`
     * in one dispatch and the UI never gets to draw the intermediate state.
     *
     * A playlist's cover is minted by the server for the request that asks for it, so
     * the same playlist asked for at two sizes is two different pictures. It is
     * therefore requested at one size - [PlaylistCoverPixels] - whatever slot it fills,
     * so a small blurred stand-in and the crisp cover it stands in for are one image.
     */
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

    /**
     * The stream url for a track, wrapped as a network source. Primitive on purpose:
     * there is only ever one answer, and it is always a url - no probing, no local
     * files, no failure state. The url carries the request's auth.
     */
    override fun audioSource(track: Track): AudioSource = AudioSource.Network(streamUrl(track.id))

    /**
     * Remembers the priority list so the settings screen can show it. No audio is
     * downloaded and [globalMax] is accepted but not enforced - this is a placeholder
     * until a real offline cache exists.
     */
    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) {
        offlineCacheSizes.value = sizes
    }

    /**
     * One triple per configured priority, with dummy counts: nothing is cached yet, so
     * every list reports zero downloaded items and zero megabytes.
     */
    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        offlineCacheSizes.map { sizes -> sizes.map { (list, _) -> Triple(list, 0, 0) } }

    /** Nothing is downloading, so the placeholder is always idle. */
    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        flowOf(Triple(null, 0, 0))
}

/**
 * One loader per source, with its own disk cache. Coil's `coil-network-okhttp`
 * registers the network fetcher automatically, so no OkHttp type is named here.
 */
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
            // The UI reads pixels out of the bitmap (palette extraction), which a
            // hardware-backed image cannot do.
            .allowHardware(false)
            .build()
        val result = loader.execute(request)
        if (result is SuccessResult) {
            // A successful request can still yield an image this module cannot read as
            // a Bitmap, so the same "no cover" answer applies - but the type is logged
            // rather than silently swallowed.
            runCatching { result.image.toBitmap() }
                .onFailure { Log.w(TAG, "cover (${size}px) unreadable: ${it.javaClass.simpleName}") }
                .getOrNull()
        } else {
            // The url carries the request's auth, so neither it nor the throwable's
            // message is logged - only the failure's type.
            val cause = (result as? ErrorResult)?.throwable
            Log.w(TAG, "cover (${size}px) failed: ${cause?.javaClass?.simpleName ?: "unknown"}")
            null
        }
    }
}
