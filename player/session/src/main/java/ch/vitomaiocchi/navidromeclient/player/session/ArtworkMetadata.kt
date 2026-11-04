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

    private val loading = HashSet<String>()

    var onLoaded: ((String) -> Unit)? = null

    fun metadataFor(track: Track, loadArtwork: Boolean = false): MediaMetadata {
        cache[track.id]?.let { return it }
        if (loadArtwork && track.coverArt.isNotBlank() && loading.add(track.id)) {
            scope.launch { load(track) }
        }
        return base(track)
    }

    private suspend fun load(track: Track) {
        val bytes = try {
            artworkFor(track)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } finally {
            loading.remove(track.id)
        }
        cache[track.id] = base(track).buildUpon().apply {
            if (bytes != null) setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }.build()
        onLoaded?.invoke(track.id)
    }

    private suspend fun artworkFor(track: Track): ByteArray? =
        withTimeoutOrNull(ARTWORK_TIMEOUT_MS) {
            val ready = try {
                library.coverArt(track, ARTWORK_SIZE).firstOrNull {
                    it is CoverArt.Ready || it is CoverArt.Missing
                } as? CoverArt.Ready
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return@withTimeoutOrNull null
            compress(ready.bitmap)
        }

    private suspend fun compress(bitmap: Bitmap): ByteArray? = runCatching {
        withContext(Dispatchers.Default) {
            ByteArrayOutputStream().use { output ->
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
        const val CACHE_SIZE = 24

        const val ARTWORK_TIMEOUT_MS = 3_000L

        const val ARTWORK_SIZE = 512

        const val ARTWORK_QUALITY = 90
    }
}
