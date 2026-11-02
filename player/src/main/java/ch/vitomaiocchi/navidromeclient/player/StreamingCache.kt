/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The process-wide on-disk cache for streamed audio.
*/

package ch.vitomaiocchi.navidromeclient.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object StreamingCache {

    private const val DIRECTORY = "media_cache"
    private const val MAX_BYTES = 64L * 1024 * 1024

    @Volatile
    private var cache: SimpleCache? = null

    fun get(context: Context): Cache? = cache ?: synchronized(this) {
        cache ?: try {
            SimpleCache(
                File(context.applicationContext.filesDir, DIRECTORY),
                LeastRecentlyUsedCacheEvictor(MAX_BYTES),
                StandaloneDatabaseProvider(context.applicationContext),
            ).also { cache = it }
        } catch (e: Exception) {
            null
        }
    }
}
