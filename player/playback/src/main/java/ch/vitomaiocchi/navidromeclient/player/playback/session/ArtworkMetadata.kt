/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Builds the notification metadata for a track and loads its cover art once into a small in-memory cache.
*/

package ch.vitomaiocchi.navidromeclient.player.session

import android.graphics.Bitmap
import androidx.media3.common.MediaMetadata
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class ArtworkMetadata(
    private val library: MediaLibrary,
    private val scope: CoroutineScope,
) {

    private val cache = object : LinkedHashMap<String, MediaMetadata>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaMetadata>) =
            size > CACHE_SIZE
    }

    private val plain = object : LinkedHashMap<String, MediaMetadata>(PLAIN_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaMetadata>) =
            size > PLAIN_CACHE_SIZE
    }

    private val loading = HashSet<String>()

    private val attempted = object : LinkedHashMap<String, Unit>(ATTEMPT_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>) =
            size > ATTEMPT_CACHE_SIZE
    }

    private val lock = Any()

    var onLoaded: ((String) -> Unit)? = null

    fun metadataFor(track: Track, loadArtwork: Boolean = false): MediaMetadata {
        val cached: MediaMetadata
        val request: Boolean
        synchronized(lock) {
            cached = cache[track.id] ?: plain.getOrPut(track.id) { base(track) }
            request = loadArtwork &&
                track.coverArt.isNotBlank() &&
                cache[track.id]?.artworkData == null &&
                attempted.put(track.id, Unit) == null &&
                loading.add(track.id)
        }
        if (request) scope.launch { load(track) }
        return cached
    }

    private suspend fun load(track: Track) {
        val bytes = try {
            artworkFor(track)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val metadata = base(track).buildUpon().apply {
            if (bytes != null) setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }.build()
        synchronized(lock) {
            loading.remove(track.id)
            cache[track.id] = metadata
        }
        if (bytes != null) onLoaded?.invoke(track.id)
    }

    private suspend fun artworkFor(track: Track): ByteArray? =
        withTimeoutOrNull(ARTWORK_TIMEOUT_MS) {
            withContext(Dispatchers.IO) { artworkBytes(track) }
        }

    private suspend fun artworkBytes(track: Track): ByteArray? {
        val ready = try {
            library.coverArt(track, ARTWORK_SIZE).firstOrNull {
                it is CoverArt.Ready || it is CoverArt.Missing
            } as? CoverArt.Ready
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        return compress(ready.bitmap)
    }

    private suspend fun compress(bitmap: Bitmap): ByteArray? = runCatching {
        withContext(Dispatchers.Default) {
            ByteArrayOutputStream(ARTWORK_BUFFER).use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, ARTWORK_QUALITY, output)) return@withContext null
                output.toByteArray()
            }
        }
    }.getOrNull()

    private fun base(track: Track): MediaMetadata = MediaMetadata.Builder()
        .setTitle(track.title)
        .setArtist(track.artist)
        .setAlbumArtist(track.artist)
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        .build()

    private companion object {
        const val CACHE_SIZE = 12

        const val PLAIN_CACHE_SIZE = 256

        const val ATTEMPT_CACHE_SIZE = 64

        const val ARTWORK_TIMEOUT_MS = 3_000L

        const val ARTWORK_SIZE = 256

        const val ARTWORK_QUALITY = 85

        const val ARTWORK_BUFFER = 32 * 1024
    }
}
