/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Serves cover art from a byte-bounded bitmap cache, rounds request sizes into shared buckets, dedupes concurrent requests for the same cover, runs at most four requests newest-first and cancels the ones nobody collects.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cover

import android.graphics.Bitmap
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import java.util.ArrayDeque
import java.util.LinkedHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive

internal class CoverPipeline(
    maxConcurrent: Int = DEFAULT_CONCURRENCY,
    cacheBytes: Int = DEFAULT_CACHE_BYTES,
    private val resolve: suspend (MediaItem, Int) -> CoverArt,
) {

    private val cache = BitmapByteCache(cacheBytes)
    private val scheduler = LifoScheduler(maxConcurrent)
    private val lock = Any()
    private val inFlight = HashMap<String, Request>()
    private val missing = HashMap<String, Long>()

    fun stream(item: MediaItem, size: Int): Flow<CoverArt> {
        val bucket = bucketSize(size)
        val key = "${item.coverArt}|$bucket"
        cache.get(key)?.let { return flowOf(CoverArt.Ready(it)) }
        if (recentlyMissing(key)) return flowOf(CoverArt.Missing)
        return load(key, item, bucket)
    }

    private fun load(key: String, item: MediaItem, bucket: Int): Flow<CoverArt> = channelFlow {
        cache.get(key)?.let {
            send(CoverArt.Ready(it))
            return@channelFlow
        }
        send(CoverArt.Loading)
        while (true) {
            val request = acquire(key, item, bucket)
            val art = try {
                request.deferred.await()
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
                continue
            } finally {
                release(key, request)
            }
            send(art)
            return@channelFlow
        }
    }

    private fun acquire(key: String, item: MediaItem, bucket: Int): Request = synchronized(lock) {
        val held = inFlight[key]
        if (held != null && !held.deferred.isCancelled) {
            held.refs++
            held
        } else {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            Request(scope.async { run(key, item, bucket) }, scope).also {
                it.refs = 1
                inFlight[key] = it
            }
        }
    }

    private fun release(key: String, request: Request) {
        val last = synchronized(lock) {
            request.refs--
            if (request.refs > 0) return@synchronized false
            if (inFlight[key] === request) inFlight.remove(key)
            true
        }
        if (!last) return
        if (!request.deferred.isCompleted) coverLog("cover cancelled $key")
        request.scope.cancel()
    }

    private suspend fun run(key: String, item: MediaItem, bucket: Int): CoverArt {
        scheduler.acquire(key)
        try {
            coverLog("cover started $key")
            val art = try {
                resolve(item, bucket)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CoverArt.Missing
            }
            if (art is CoverArt.Ready) {
                art.bitmap.prepareToDraw()
                cache.put(key, art.bitmap)
                synchronized(lock) { missing.remove(key) }
            } else if (art is CoverArt.Missing) {
                rememberMissing(key)
            }
            return art
        } finally {
            scheduler.release()
        }
    }

    private fun recentlyMissing(key: String): Boolean = synchronized(lock) {
        val at = missing[key] ?: return@synchronized false
        if (System.nanoTime() - at <= MISSING_TTL_NANOS) return@synchronized true
        missing.remove(key)
        false
    }

    private fun rememberMissing(key: String) {
        synchronized(lock) {
            if (missing.size >= MISSING_LIMIT) missing.clear()
            missing[key] = System.nanoTime()
        }
    }

    private class Request(val deferred: Deferred<CoverArt>, val scope: CoroutineScope) {
        var refs = 0
    }
}

private const val MISSING_TTL_NANOS = 10_000_000_000L
private const val MISSING_LIMIT = 256

internal fun bucketSize(size: Int): Int {
    val requested = size.coerceAtLeast(1)
    return BUCKETS.firstOrNull { requested <= it } ?: BUCKETS.last()
}

private val BUCKETS = intArrayOf(128, 300, 600, 1024)

private class BitmapByteCache(private val maxBytes: Int) {

    private val lock = Any()

    private val entries = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            false
    }

    private var bytes = 0

    fun get(key: String): Bitmap? = synchronized(lock) { entries[key] }

    fun put(key: String, bitmap: Bitmap) {
        val size = bitmap.byteCount
        synchronized(lock) {
            entries.remove(key)?.let { bytes -= it.byteCount }
            entries[key] = bitmap
            bytes += size
            val iterator = entries.entries.iterator()
            while (bytes > maxBytes && iterator.hasNext()) {
                val eldest = iterator.next()
                bytes -= eldest.value.byteCount
                iterator.remove()
            }
        }
    }
}

private class LifoScheduler(private val maxConcurrent: Int) {

    private class Ticket(val key: String) {
        val granted = CompletableDeferred<Unit>()
    }

    private val lock = Any()
    private val waiting = ArrayDeque<Ticket>()
    private var active = 0

    suspend fun acquire(key: String) {
        val ticket = synchronized(lock) {
            if (active < maxConcurrent) {
                active++
                null
            } else {
                Ticket(key).also { waiting.addLast(it) }
            }
        } ?: return
        try {
            ticket.granted.await()
        } catch (e: CancellationException) {
            val granted = synchronized(lock) {
                waiting.remove(ticket)
                ticket.granted.isCompleted
            }
            if (granted) release() else coverLog("cover cancelled $key (waiting)")
            throw e
        }
    }

    fun release() {
        synchronized(lock) {
            while (true) {
                val ticket = waiting.pollLast() ?: break
                if (ticket.granted.complete(Unit)) return
            }
            active--
        }
    }
}

private const val DEFAULT_CONCURRENCY = 4
private const val DEFAULT_CACHE_BYTES = 32 * 1024 * 1024
private const val TAG = "CoverPipeline"

private fun coverLog(message: String) {
    val logged = runCatching { android.util.Log.d(TAG, message) }.isSuccess
    if (!logged) println("$TAG: $message")
}
