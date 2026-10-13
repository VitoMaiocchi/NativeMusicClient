package ch.vitomaiocchi.navidromeclient.mediaSources

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.MediaSources
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** The disk cache cap. Change this constant, or pass `diskCacheBytes` to the constructor. */
const val DEFAULT_DISK_CACHE_BYTES: Long = 1024L * 1024 * 1024 // 1 GiB

private const val CACHE_DIRECTORY = "image_cache"
private const val TAG = "MediaSources"

/**
 * The size every playlist cover is fetched at, whatever the caller asked for.
 *
 * Unlike album and artist art - a fixed file the server can resize - a playlist
 * cover is *generated*, and Navidrome mints a fresh image for every request: two
 * requests for the same playlist come back as two different pictures. The ui asks
 * for each cover twice (a small blurred stand-in, then the real one), so with a
 * size per call the stand-in is a different image from the one it stands in for -
 * "the low res first thing does not work".
 *
 * Pinning both the url and the request to one size makes every request for a
 * playlist byte-identical, so Coil de-duplicates them, answers the second from its
 * cache and the server is asked only once. One request, one image - and it is
 * always the full-resolution one. 1024 is the widest cover edge the app asks for
 * elsewhere (the [MediaSources] callers cap at 1024), so it is a full-resolution
 * request here.
 */
internal const val PLAYLIST_COVER_PIXELS: Int = 1024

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

    override fun coverArt(track: Track, size: Int): Flow<CoverArt> = coverArt(track.coverArt, size)

    override fun coverArt(album: Album, size: Int): Flow<CoverArt> = coverArt(album.coverArt, size)

    override fun coverArt(artist: Artist, size: Int): Flow<CoverArt> = coverArt(artist.coverArt, size)

    /**
     * A playlist cover ignores [size] and is always fetched at
     * [PLAYLIST_COVER_PIXELS]: the server generates a new image per request, so the
     * size must not vary or the two requests the ui makes for one cover would not
     * match. See [PLAYLIST_COVER_PIXELS].
     */
    override fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt> =
        coverArt(playlist.coverArt, PLAYLIST_COVER_PIXELS)

    /**
     * The stream url for a track, wrapped as a network source. Primitive on purpose:
     * there is only ever one answer, and it is always a url - no probing, no local
     * files, no failure state. The url carries the request's auth.
     */
    override fun audioSource(track: Track): AudioSource = AudioSource.Network(streamUrl(track.id))

    /**
     * Emits [CoverArt.Loading] and then exactly one result - for every id, including
     * a blank one. A cover that cannot be drawn - no id, a failed request, or a decode
     * error - is [CoverArt.Missing], never an exception: the UI collects this flow for
     * the life of a screen, so a failure must not take the screen down with it.
     *
     * A blank id takes no suspension point, so it still emits `Loading` and `Missing`
     * in one dispatch and the UI never gets to draw the intermediate state.
     */
    private fun coverArt(coverArtId: String, size: Int): Flow<CoverArt> = flow {
        emit(CoverArt.Loading)
        if (coverArtId.isBlank()) {
            emit(CoverArt.Missing)
            return@flow
        }
        val pixels = size.coerceAtLeast(1)
        val bitmap = loader(coverArtUrl(coverArtId, pixels), pixels)
        emit(if (bitmap == null) CoverArt.Missing else CoverArt.Ready(bitmap))
    }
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
