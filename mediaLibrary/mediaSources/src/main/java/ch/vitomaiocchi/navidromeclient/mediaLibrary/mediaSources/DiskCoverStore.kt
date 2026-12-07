/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
CoverStore implementation: fetches, decodes and caches cover art in memory and on disk.
*/

@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ch.vitomaiocchi.navidromeclient.mediaLibrary.mediaSources

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.LruCache
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.CoverStore
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

internal val COVER_BUCKETS = intArrayOf(128, 256, 512, 1024)

internal fun coverBucket(size: Int): Int =
    COVER_BUCKETS.firstOrNull { size <= it } ?: COVER_BUCKETS.last()

internal fun coverMemoryKey(coverArtId: String, bucket: Int): String = "$coverArtId@$bucket"

class DiskCoverStore(context: Context, private val remote: RemoteLibrary) : CoverStore {
    private val appContext = context.applicationContext
    private val coversDir = File(appContext.cacheDir, "covers")
    private val pinnedDir = File(appContext.filesDir, "covers_pinned")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val networkDispatcher = Dispatchers.IO.limitedParallelism(4)
    private val decodeDispatcher = Dispatchers.Default.limitedParallelism(2)

    private val maxMemoryBytes =
        (appContext.getSystemService(ActivityManager::class.java).memoryClass * 1024L * 1024L / 8)
            .coerceAtLeast(1024L)

    private val bucketsById = ConcurrentHashMap<String, MutableSet<Int>>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val writes = AtomicInteger()
    private val loads = HashMap<String, Load>()
    private val loadsLock = Any()

    private val memory = object : LruCache<String, Bitmap>(maxMemoryBytes.toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: Bitmap,
            newValue: Bitmap?,
        ) {
            val separator = key.lastIndexOf('@')
            if (separator <= 0) return
            val id = key.substring(0, separator)
            val bucket = key.substring(separator + 1).toIntOrNull() ?: return
            bucketsById[id]?.remove(bucket)
        }
    }

    @Volatile
    private var pinJob: Job? = null

    init {
        scope.launch {
            coversDir.mkdirs()
            pinnedDir.mkdirs()
            trimDiskCache()
        }
    }

    override fun coverArt(coverArtId: String, size: Int): Entry<CoverArt> {
        if (coverArtId.isBlank()) {
            return object : Entry<CoverArt> {
                override fun peek(): CoverArt = CoverArt.Missing
                override fun observe(): Flow<CoverArt?> = flowOf(CoverArt.Missing)
            }
        }
        val bucket = coverBucket(size)
        val key = coverMemoryKey(coverArtId, bucket)
        return object : Entry<CoverArt> {
            override fun peek(): CoverArt? {
                memoryGet(coverArtId, bucket, largerOnly = true)?.let { return CoverArt.Ready(it) }
                if (missing.contains(coverArtId)) return CoverArt.Missing
                return null
            }

            override fun observe(): Flow<CoverArt?> = flow {
                peek()?.let {
                    emit(it)
                    return@flow
                }
                emit(null)
                emit(load(coverArtId, bucket, key))
            }
        }
    }

    override fun pin(coverArtIds: Set<String>) {
        val previous = pinJob
        val ids = coverArtIds.filter { it.isNotBlank() }.distinct()
        pinJob = scope.launch {
            previous?.cancelAndJoin()
            pinnedDir.mkdirs()
            val wanted = ids.mapTo(HashSet()) { safeFileName(it) }
            pinnedDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name !in wanted) file.delete()
            }
            for (id in ids) {
                val file = File(pinnedDir, safeFileName(id))
                if (file.isFile && file.length() > 0) continue
                downloadPinned(id, file)
            }
        }
    }

    private fun acquire(coverArtId: String, bucket: Int, key: String): Load =
        synchronized(loadsLock) {
            val existing = loads[key]
            if (existing != null) {
                existing.observers++
                return@synchronized existing
            }
            val deferred = scope.async { loadInternal(coverArtId, bucket, key) }
            val load = Load(deferred)
            loads[key] = load
            deferred.invokeOnCompletion {
                synchronized(loadsLock) {
                    if (loads[key] === load) loads.remove(key)
                }
            }
            load
        }

    private fun release(load: Load) {
        synchronized(loadsLock) {
            load.observers--
            if (load.observers <= 0 && !load.deferred.isCompleted) load.deferred.cancel()
        }
    }

    private suspend fun load(coverArtId: String, bucket: Int, key: String): CoverArt {
        val load = acquire(coverArtId, bucket, key)
        return try {
            load.deferred.await()
        } finally {
            release(load)
        }
    }

    private suspend fun loadInternal(
        coverArtId: String,
        bucket: Int,
        key: String,
    ): CoverArt {
        memoryGet(coverArtId, bucket, largerOnly = true)?.let { return CoverArt.Ready(it) }
        if (missing.contains(coverArtId)) return CoverArt.Missing

        val pinned = File(pinnedDir, safeFileName(coverArtId))
        if (pinned.isFile) {
            val bitmap = decode(pinned, bucket)
            if (bitmap != null) {
                cache(coverArtId, bucket, bitmap)
                return CoverArt.Ready(bitmap)
            }
            pinned.delete()
        }

        val disk = diskFile(coverArtId, bucket)
        if (disk.isFile) {
            val bitmap = decode(disk, bucket)
            if (bitmap != null) {
                disk.setLastModified(System.currentTimeMillis())
                cache(coverArtId, bucket, bitmap)
                return CoverArt.Ready(bitmap)
            }
            disk.delete()
        }

        while (true) {
            if (missing.contains(coverArtId)) return CoverArt.Missing
            if (remote.connection.value == Connection.OFFLINE) {
                fallback(coverArtId, bucket)?.let { return it }
                remote.connection.first { it == Connection.ONLINE }
                continue
            }
            try {
                return fetch(coverArtId, bucket, disk)
            } catch (e: IOException) {
                fallback(coverArtId, bucket)?.let { return it }
                if (e is CoverHttpException && remote.connection.value == Connection.ONLINE) throw e
                if (remote.connection.value == Connection.ONLINE) delay(2_000)
                remote.connection.first { it == Connection.ONLINE }
            }
        }
    }

    private fun memoryGet(coverArtId: String, bucket: Int, largerOnly: Boolean): Bitmap? {
        for (candidate in COVER_BUCKETS) {
            if (largerOnly && candidate < bucket) continue
            val bitmap = memory.get(coverMemoryKey(coverArtId, candidate))
            if (bitmap != null) return bitmap
        }
        return null
    }

    private fun cache(coverArtId: String, bucket: Int, bitmap: Bitmap) {
        synchronized(memory) {
            memory.put(coverMemoryKey(coverArtId, bucket), bitmap)
            bucketsById.getOrPut(coverArtId) { ConcurrentHashMap.newKeySet() }.add(bucket)
        }
    }

    private fun diskFile(coverArtId: String, bucket: Int): File =
        File(coversDir, "${safeFileName(coverArtId)}@$bucket")

    private suspend fun fallback(coverArtId: String, bucket: Int): CoverArt? {
        memoryGet(coverArtId, bucket, largerOnly = false)?.let { return CoverArt.Ready(it) }
        val file = findDiskFile(coverArtId) ?: return null
        val bitmap = decode(file, bucket)
        if (bitmap == null) {
            file.delete()
            return null
        }
        file.setLastModified(System.currentTimeMillis())
        cache(coverArtId, bucket, bitmap)
        return CoverArt.Ready(bitmap)
    }

    private fun findDiskFile(coverArtId: String): File? {
        val prefix = "${safeFileName(coverArtId)}@"
        val files = coversDir.listFiles { file ->
            file.isFile && file.name.startsWith(prefix) && !file.name.endsWith(".tmp")
        } ?: return null
        return files.maxByOrNull { file ->
            file.name.substringAfterLast('@').substringBefore('.').toIntOrNull() ?: 0
        }
    }

    private suspend fun fetch(coverArtId: String, bucket: Int, disk: File): CoverArt {
        val url = remote.coverArtUrl(coverArtId, bucket)
        val request = Request.Builder().url(url).build()
        val response = withContext(networkDispatcher) { mediaHttpClient.newCall(request).await() }
        response.use { result ->
            if (result.code == 404) {
                missing.add(coverArtId)
                return CoverArt.Missing
            }
            if (!result.isSuccessful) throw CoverHttpException(result.code)

            val tmp = File(coversDir, "${safeFileName(coverArtId)}@$bucket.tmp")
            withContext(networkDispatcher) {
                coversDir.mkdirs()
                try {
                    result.body.byteStream().use { input ->
                        tmp.outputStream().use { output ->
                            val buffer = ByteArray(COPY_BUFFER)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    moveReplacing(tmp, disk)
                } catch (t: Throwable) {
                    tmp.delete()
                    throw t
                }
            }

            noteWrite()
            val bitmap = decode(disk, bucket)
            if (bitmap == null) {
                disk.delete()
                missing.add(coverArtId)
                return CoverArt.Missing
            }
            cache(coverArtId, bucket, bitmap)
            return CoverArt.Ready(bitmap)
        }
    }

    private suspend fun decode(file: File, bucket: Int): Bitmap? =
        withContext(decodeDispatcher) {
            try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
                    val longest = max(info.size.width, info.size.height)
                    if (longest > bucket) {
                        val scale = bucket.toFloat() / longest
                        decoder.setTargetSize(
                            (info.size.width * scale).roundToInt().coerceAtLeast(1),
                            (info.size.height * scale).roundToInt().coerceAtLeast(1),
                        )
                    }
                }
            } catch (e: Exception) {
                null
            }
        }

    private suspend fun downloadPinned(coverArtId: String, target: File) {
        val tmp = File(pinnedDir, "${safeFileName(coverArtId)}.tmp")
        var attempts = 0
        while (true) {
            if (remote.connection.value != Connection.ONLINE) {
                remote.connection.first { it == Connection.ONLINE }
            }
            try {
                val url = remote.coverArtUrl(coverArtId, PINNED_BUCKET)
                val request = Request.Builder().url(url).build()
                val response = withContext(networkDispatcher) {
                    mediaHttpClient.newCall(request).await()
                }
                response.use { result ->
                    if (result.code == 404) return
                    if (!result.isSuccessful) throw CoverHttpException(result.code)
                    withContext(Dispatchers.IO) {
                        try {
                            result.body.byteStream().use { input ->
                                tmp.outputStream().use { output ->
                                    val buffer = ByteArray(COPY_BUFFER)
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        output.write(buffer, 0, read)
                                    }
                                }
                            }
                            moveReplacing(tmp, target)
                        } catch (t: Throwable) {
                            tmp.delete()
                            throw t
                        }
                    }
                }
                return
            } catch (e: IOException) {
                tmp.delete()
                attempts++
                if (attempts >= PIN_ATTEMPTS) return
                if (remote.connection.value == Connection.ONLINE) delay(1_000)
                remote.connection.first { it == Connection.ONLINE }
            }
        }
    }

    private fun noteWrite() {
        if (writes.incrementAndGet() % TRIM_EVERY_WRITES == 0) {
            scope.launch { trimDiskCache() }
        }
    }

    private suspend fun trimDiskCache() = withContext(Dispatchers.IO) {
        coversDir.mkdirs()
        val files = coversDir.listFiles()?.filter { it.isFile } ?: return@withContext
        var total = files.sumOf { it.length() }
        if (total <= MAX_DISK_BYTES) return@withContext
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= TARGET_DISK_BYTES) break
            val length = file.length()
            if (file.delete()) total -= length
        }
    }

    private fun moveReplacing(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private class Load(val deferred: Deferred<CoverArt>) {
        var observers = 1
    }

    private class CoverHttpException(status: Int) : IOException("cover art HTTP $status")

    private companion object {
        const val PINNED_BUCKET = 512
        const val COPY_BUFFER = 64 * 1024
        const val TRIM_EVERY_WRITES = 50
        const val MAX_DISK_BYTES = 300L * 1024 * 1024
        const val TARGET_DISK_BYTES = 250L * 1024 * 1024
        const val PIN_ATTEMPTS = 3
    }
}
