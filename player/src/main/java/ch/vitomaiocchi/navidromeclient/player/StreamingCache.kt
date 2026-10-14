package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * The one audio cache for the process: what has been streamed is kept on disk.
 *
 * A track is downloaded as it plays, so scrubbing back, replaying it, or a brief
 * network drop in the middle is served from disk instead of the network - the drop
 * stops being audible, and the reconnect is cheap. The tail that has not been
 * reached yet is still fetched on demand, so laziness in the queue is untouched.
 *
 * It lives under `filesDir` (not `cacheDir`, which the system evicts at any
 * moment) and is capped, so caching a whole library stays bounded. [SimpleCache]
 * must be a singleton per directory; the app is single-process, so one is held
 * here and shared by every engine.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object StreamingCache {

    private const val DIRECTORY = "media_cache"
    private const val MAX_BYTES = 512L * 1024 * 1024

    @Volatile
    private var cache: SimpleCache? = null

    fun get(context: Context): Cache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.applicationContext.filesDir, DIRECTORY),
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it }
    }
}
