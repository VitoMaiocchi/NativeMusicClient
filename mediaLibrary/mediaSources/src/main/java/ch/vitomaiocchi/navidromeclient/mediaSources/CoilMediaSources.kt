/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The MediaSources implementation over Coil. It loads cover art for every media type and owns the persistent offline audio and cover caches, filling them from the configured library lists within the configured budget.
*/

package ch.vitomaiocchi.navidromeclient.mediaSources

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.MediaSources
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Base64
import java.util.HexFormat
import kotlin.math.roundToInt
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

const val DEFAULT_DISK_CACHE_BYTES: Long = 1024L * 1024 * 1024

private const val CACHE_DIRECTORY = "image_cache"
private const val AUDIO_DIRECTORY = "offline_audio"
private const val COVER_DIRECTORY = "offline_covers"
private const val PREFERENCES = "media_sources_offline_cache"
private const val KEY_LISTS = "lists"
private const val KEY_GLOBAL_MAX = "global_max_mb"
private const val TAG = "MediaSources"
private const val BYTES_PER_MB = 1024L * 1024
private const val PERMANENT_COVER_PIXELS = 1024
private const val WEBP_QUALITY = 90
private const val NETWORK_CHECK_MS = 2_000L
private const val REFRESH_WAIT_MS = 1_500L
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 30_000
private const val COVER_MAX_REQUESTS = 64
private const val COVER_MAX_REQUESTS_PER_HOST = 16
private const val COVER_KEEP_ALIVE_MINUTES = 5L
private const val COPY_BUFFER = 64 * 1024
private const val COVER_FETCH_BATCH = 1
private const val COVER_PREFETCH_GAP_MS = 150L
private const val COVER_PREFETCH_DEFER_MS = 4_000L
private const val COVER_PREFETCH_POLL_MS = 100L
private const val OFFLINE_PUBLISH_INTERVAL_NS = 200_000_000L
private const val NO_PERMANENT_COVER_LIMIT = 4_096
private const val FALLBACK_KNOWN_LIMIT = 4_096
private const val NAME_CACHE_LIMIT = 8_192
private const val ENTRY_PARALLELISM = 8
private const val CACHE_REPORT_EVERY = 10

internal typealias CoverLoader = suspend (url: String, size: Int) -> Bitmap?

internal sealed interface FetchResult {
    data class Success(val bytes: Long) : FetchResult
    data object TooLarge : FetchResult
    data object Failed : FetchResult
}

internal fun interface AudioFetcher {
    suspend fun fetch(url: String, target: File, maxBytes: Long): FetchResult
}

class CoilMediaSources internal constructor(
    private val context: Context,
    private val coverArtUrl: (coverArtId: String, size: Int) -> String,
    private val streamUrl: (trackId: String) -> String,
    private val loader: CoverLoader,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val library: () -> MediaLibrary? = { null },
    private val fetcher: AudioFetcher = HttpAudioFetcher(),
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE),
    private val audioDir: File = File(context.filesDir, AUDIO_DIRECTORY),
    private val coverDir: File = File(context.filesDir, COVER_DIRECTORY),
) : MediaSources {

    private val _cacheSize = MutableStateFlow<List<Triple<AbstractList<*>, Int, Int>>>(emptyList())
    private val _downloading = MutableStateFlow(Triple<Track?, Int, Int>(null, 0, 0))
    private val _coverIds = MutableStateFlow<Set<String>>(emptySet())
    private val _offlineChanges = MutableSharedFlow<Unit>(
        replay = 1,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val lock = Mutex()
    private val coverWriteLock = Mutex()
    private val scheduleLock = Any()
    private val audioNames = ConcurrentHashMap<String, String>()
    private val knownMissing = ConcurrentHashMap.newKeySet<String>()
    private val fallbackKnown = ConcurrentHashMap<String, Boolean>()
    private val coverNames = ConcurrentHashMap<String, String>()
    private val noPermanentCover = ConcurrentHashMap.newKeySet<String>()
    private val permanentCover = ConcurrentHashMap.newKeySet<String>()
    private val activeCoverLoads = AtomicInteger()

    @Volatile
    private var offlinePublishedAt = 0L

    @Volatile
    private var generation = 0L

    @Volatile
    private var offlineAudio: Set<String>? = null

    private var reconcileJob: Job? = null

    private var config: List<Pair<AbstractList<*>, Int>> = readConfig()
    private var trackCounts: Map<String, Int> = emptyMap()
    private var globalMaxMb: Int = prefs.getInt(KEY_GLOBAL_MAX, 0)

    val offlineChanges: Flow<Unit> = _offlineChanges.asSharedFlow()

    init {
        _cacheSize.value = config.map { (list, _) -> Triple(list, 0, 0) }
    }

    constructor(
        context: Context,
        coverArtUrl: (coverArtId: String, size: Int) -> String,
        streamUrl: (trackId: String) -> String,
        diskCacheBytes: Long = DEFAULT_DISK_CACHE_BYTES,
        library: () -> MediaLibrary? = { null },
    ) : this(
        context = context.applicationContext,
        coverArtUrl = coverArtUrl,
        streamUrl = streamUrl,
        loader = okHttpCoverLoader(context.applicationContext, diskCacheBytes),
        library = library,
    )

    fun start() {
        if (offlineAudio == null) {
            scope.launch {
                refreshOfflineAudio()
                publishOffline(force = true)
            }
        }
        scheduleReconcile()
    }

    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> = flow {
        val coverArt = item.coverArt
        if (coverArt.isBlank()) {
            emit(CoverArt.Loading)
            emit(CoverArt.Missing)
            return@flow
        }
        val pixels = size.coerceAtLeast(1)
        val permanent = readPermanentCover(coverArt, pixels)
        if (permanent != null) {
            emit(CoverArt.Ready(permanent))
            return@flow
        }
        emit(CoverArt.Loading)
        activeCoverLoads.incrementAndGet()
        val bitmap = try {
            loader(coverArtUrl(coverArt, pixels), pixels)
        } catch (e: CancellationException) {
            Log.d(TAG, "cover cancelled: $coverArt @$pixels")
            throw e
        } finally {
            activeCoverLoads.decrementAndGet()
        }
        if (bitmap != null && coverArt in _coverIds.value && bitmap.width >= PERMANENT_COVER_PIXELS) {
            scope.launch { savePermanentCover(coverArt, bitmap) }
        }
        emit(if (bitmap == null) CoverArt.Missing else CoverArt.Ready(bitmap))
    }.flowOn(Dispatchers.IO)

    override fun audioSource(track: Track): AudioSource =
        if (isAvailableOffline(track)) {
            AudioSource.File(audioFile(track.id).absolutePath)
        } else {
            AudioSource.Network(streamUrl(track.id))
        }

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) {
        config = sizes.toList()
        globalMaxMb = globalMax
        prefs.edit()
            .putString(KEY_LISTS, encodeConfig())
            .putInt(KEY_GLOBAL_MAX, globalMax)
            .apply()
        _cacheSize.value = config.map { (list, _) -> Triple(list, 0, 0) }
        scheduleReconcile()
    }

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        _cacheSize.asStateFlow()

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> = _downloading.asStateFlow()

    override fun isAvailableOffline(track: Track): Boolean {
        val names = offlineAudio
        if (names != null) return audioFileName(track.id) in names
        fallbackKnown[track.id]?.let { return it }
        val available = hasAudioFile(track.id)
        if (!available) knownMissing += track.id
        if (fallbackKnown.size >= FALLBACK_KNOWN_LIMIT) fallbackKnown.clear()
        fallbackKnown[track.id] = available
        return available
    }

    private fun hasAudioFile(trackId: String): Boolean {
        val file = audioFile(trackId)
        return file.isFile && file.length() > 0
    }

    private fun refreshOfflineAudio() {
        val names = HashSet<String>()
        audioDir.listFiles()?.forEach { file ->
            if (file.isFile && file.length() > 0 && !file.name.endsWith(".part")) names += file.name
        }
        offlineAudio = names
        knownMissing.clear()
        fallbackKnown.clear()
    }

    private fun scheduleReconcile() {
        synchronized(scheduleLock) {
            val current = ++generation
            reconcileJob?.cancel()
            reconcileJob = scope.launch {
                lock.withLock {
                    if (current != generation) return@withLock
                    try {
                        reconcile(current)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "offline cache: ${e.message}")
                    }
                }
            }
        }
    }

    private suspend fun reconcile(current: Long) {
        try {
            reconcileConfigured(current)
        } finally {
            _downloading.value = IDLE
        }
    }

    private suspend fun reconcileConfigured(current: Long) {
        val sizes = config
        val maxMb = globalMaxMb
        _downloading.value = IDLE
        if (sizes.isEmpty()) {
            clearCaches()
            return
        }
        val mediaLibrary = library()
        if (mediaLibrary == null) {
            _cacheSize.value = sizes.map { (list, _) -> Triple(list, 0, 0) }
            return
        }
        ensureDirectories()
        cleanupTemporary()
        refreshOfflineAudio()
        val online = hasNetwork(mediaLibrary)

        val previous = trackCounts
        val counts = HashMap<String, Int>()
        val resolved = ArrayList<ResolvedList>(sizes.size)
        var incomplete = false
        for ((list, limit) in sizes) {
            currentCoroutineContext().ensureActive()
            val listPlan = try {
                resolveList(mediaLibrary, list, limit, online, previous, counts)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                incomplete = true
                ResolvedList(list, emptyList())
            }
            if (online && limit > 0 && listPlan.items.isEmpty() &&
                (previous[encodeList(list)] ?: 0) > 0
            ) {
                incomplete = true
            }
            resolved += listPlan
        }
        if (current != generation) return
        if (!incomplete) trackCounts = counts

        val queue = ArrayList<Track>()
        val seen = LinkedHashSet<String>()
        for (listPlan in resolved) {
            val owned = ArrayList<Track>()
            for (item in listPlan.items) {
                for (track in item.tracks) {
                    if (seen.add(track.id)) {
                        queue += track
                        owned += track
                    }
                }
            }
            listPlan.owned = owned
        }

        if (online && !incomplete) pruneAudio(seen)
        val maxBytes = maxMb.coerceAtLeast(0).toLong() * BYTES_PER_MB
        var used = trimToBudget(queue, maxBytes)
        val missing = queue.filterNot(::isAvailableOffline)
        val total = missing.size
        var completed = 0
        if (missing.isNotEmpty()) {
            _downloading.value = Triple(missing.first(), 0, total)
            for ((position, track) in missing.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (current != generation) return
                if (maxBytes - used <= 0) break
                _downloading.value = Triple(track, completed, total)
                val temp = temporaryAudioFile(track.id)
                val result = try {
                    fetcher.fetch(streamUrl(track.id), temp, maxBytes - used)
                } catch (e: CancellationException) {
                    temp.delete()
                    throw e
                } catch (e: Exception) {
                    FetchResult.Failed
                }
                when (result) {
                    is FetchResult.Success -> {
                        if (temp.isFile && temp.length() > 0) {
                            val target = audioFile(track.id)
                            if (target.exists()) target.delete()
                            if (temp.renameTo(target)) {
                                used += target.length()
                                completed++
                                offlineAudio = (offlineAudio ?: emptySet()) + target.name
                                publishOffline()
                            } else {
                                temp.delete()
                            }
                        } else {
                            temp.delete()
                        }
                    }

                    FetchResult.TooLarge -> {
                        temp.delete()
                    }

                    FetchResult.Failed -> temp.delete()
                }
                if ((position + 1) % CACHE_REPORT_EVERY == 0) publishCacheReport(resolved)
            }
        }

        trimToBudget(queue, maxBytes)
        publishOffline(force = true)
        publishCacheReport(resolved)
        ensureCovers(resolved, online, online && !incomplete)
        publishOffline(force = true)
    }

    private suspend fun resolveList(
        mediaLibrary: MediaLibrary,
        list: AbstractList<*>,
        limit: Int,
        online: Boolean,
        previous: Map<String, Int>,
        counts: MutableMap<String, Int>,
    ): ResolvedList {
        if (limit <= 0) return ResolvedList(list, emptyList())
        val expected = previous[encodeList(list)] ?: limit
        val items = when (list) {
            is TrackList -> entries(mediaLibrary, list, limit, online, expectedSize = expected)
                .map { track -> PlannedItem(track.coverArt, emptyList(), listOf(track)) }

            is AlbumList -> entries(mediaLibrary, list, limit, online, expectedSize = expected).map { album ->
                val tracks = resolveTracks(
                    mediaLibrary, TrackList.Album(album.id), online, previous, counts,
                )
                PlannedItem(album.coverArt, emptyList(), tracks)
            }

            is ArtistList -> entries(mediaLibrary, list, limit, online, expectedSize = expected).map { artist ->
                val albums = resolveEntries(
                    mediaLibrary, AlbumList.Artist(artist.id), online, previous, counts,
                )
                val tracks = albums.flatMap { album ->
                    resolveTracks(mediaLibrary, TrackList.Album(album.id), online, previous, counts)
                }
                PlannedItem(artist.coverArt, albums.map { it.coverArt }, tracks)
            }

            PlaylistList -> entries(mediaLibrary, PlaylistList, limit, online, expectedSize = expected).map { playlist ->
                val tracks = resolveEntries(
                    mediaLibrary,
                    TrackList.Playlist(playlist.id),
                    online,
                    previous,
                    counts,
                    knownSize = playlist.songCount,
                )
                PlannedItem(playlist.coverArt, emptyList(), tracks)
            }
        }
        counts[encodeList(list)] = items.size
        return ResolvedList(list, items)
    }

    private suspend fun resolveTracks(
        mediaLibrary: MediaLibrary,
        list: TrackList,
        online: Boolean,
        previous: Map<String, Int>,
        counts: MutableMap<String, Int>,
    ): List<Track> = resolveEntries(mediaLibrary, list, online, previous, counts)

    private suspend fun <T : MediaItem> resolveEntries(
        mediaLibrary: MediaLibrary,
        list: AbstractList<T>,
        online: Boolean,
        previous: Map<String, Int>,
        counts: MutableMap<String, Int>,
        knownSize: Int = 0,
    ): List<T> {
        val key = encodeList(list)
        val expected = maxOf(knownSize, previous[key] ?: 0)
        val rows = entries(mediaLibrary, list, Int.MAX_VALUE, online, expectedSize = expected)
        counts[key] = rows.size
        return rows
    }

    private suspend fun <T : MediaItem> entries(
        mediaLibrary: MediaLibrary,
        list: AbstractList<T>,
        limit: Int,
        online: Boolean,
        expectedSize: Int = 0,
    ): List<T> {
        var rows = mediaLibrary.getList(list).first()
        val behind = online && (rows.size == 0 || rows.size < expectedSize)
        if (behind) {
            withTimeoutOrNull(REFRESH_WAIT_MS) {
                mediaLibrary.getList(list).first { it.size > rows.size }
            }?.let { rows = it }
        }
        val count = minOf(rows.size, limit.coerceAtLeast(0))
        val out = ArrayList<T>(count)
        var start = 0
        while (start < count) {
            currentCoroutineContext().ensureActive()
            val end = minOf(start + ENTRY_PARALLELISM, count)
            val resolved = coroutineScope {
                (start until end).map { index ->
                    async {
                        rows[index].peek() ?: try {
                            rows[index].observe().last()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                }.awaitAll()
            }
            resolved.forEach { if (it != null) out += it }
            start = end
        }
        return out
    }

    private suspend fun hasNetwork(mediaLibrary: MediaLibrary): Boolean = try {
        withTimeoutOrNull(NETWORK_CHECK_MS) { !mediaLibrary.offline().first() } ?: false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    private fun publishCacheReport(resolved: List<ResolvedList>) {
        val claimed = HashSet<String>()
        _cacheSize.value = resolved.map { listPlan ->
            var bytes = 0L
            for (track in listPlan.owned) {
                if (!claimed.add(track.id)) continue
                val file = audioFile(track.id)
                if (file.isFile) bytes += file.length()
            }
            val items = listPlan.items.count { item ->
                item.tracks.isNotEmpty() && item.tracks.all(::isAvailableOffline)
            }
            Triple(listPlan.list, items, bytesToMegabytes(bytes))
        }
    }

    private suspend fun ensureCovers(resolved: List<ResolvedList>, online: Boolean, prune: Boolean) {
        val covers = LinkedHashSet<String>()
        for (listPlan in resolved) {
            for (item in listPlan.items) {
                val offlineTracks = item.tracks.filter(::isAvailableOffline)
                if (offlineTracks.isEmpty()) continue
                item.coverArt.takeIf { it.isNotBlank() }?.let(covers::add)
                item.extraCovers.filter { it.isNotBlank() }.forEach(covers::add)
                offlineTracks.map { it.coverArt }.filter { it.isNotBlank() }.forEach(covers::add)
            }
        }
        _coverIds.value = covers
        if (online) {
            awaitVisibleCoverLoads()
            for ((position, batch) in covers.chunked(COVER_FETCH_BATCH).withIndex()) {
                currentCoroutineContext().ensureActive()
                if (position > 0) delay(COVER_PREFETCH_GAP_MS)
                coroutineScope {
                    batch.forEach { cover -> launch { ensurePermanentCover(cover) } }
                }
            }
        }
        if (prune) pruneCovers(covers)
    }

    private suspend fun awaitVisibleCoverLoads() {
        var waited = 0L
        while (activeCoverLoads.get() > 0 && waited < COVER_PREFETCH_DEFER_MS) {
            delay(COVER_PREFETCH_POLL_MS)
            waited += COVER_PREFETCH_POLL_MS
        }
    }

    private suspend fun ensurePermanentCover(coverArtId: String) {
        if (coverArtId in permanentCover) return
        if (coverFile(coverArtId).isFile) {
            rememberPermanentCover(coverArtId)
            return
        }
        val bitmap = try {
            loader(coverArtUrl(coverArtId, PERMANENT_COVER_PIXELS), PERMANENT_COVER_PIXELS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        savePermanentCover(coverArtId, bitmap)
    }

    private fun publishOffline(force: Boolean = false) {
        val now = System.nanoTime()
        if (!force && now - offlinePublishedAt < OFFLINE_PUBLISH_INTERVAL_NS) return
        offlinePublishedAt = now
        _offlineChanges.tryEmit(Unit)
    }

    private fun clearCaches() {
        deleteChildren(audioDir)
        deleteChildren(coverDir)
        offlineAudio = emptySet()
        knownMissing.clear()
        fallbackKnown.clear()
        noPermanentCover.clear()
        permanentCover.clear()
        _coverIds.value = emptySet()
        _cacheSize.value = emptyList()
        _downloading.value = IDLE
        publishOffline(force = true)
    }

    private fun pruneAudio(desired: Set<String>) {
        if (!audioDir.isDirectory) return
        val keep = desired.mapTo(HashSet()) { audioFileName(it) }
        var removed = false
        audioDir.listFiles()?.forEach { file ->
            if (file.name !in keep && file.delete()) removed = true
        }
        if (removed) refreshOfflineAudio()
    }

    private fun pruneCovers(desired: Set<String>) {
        if (!coverDir.isDirectory) return
        val keep = desired.mapTo(HashSet()) { coverFileName(it) }
        var removed = false
        coverDir.listFiles()?.forEach { file -> if (file.name !in keep && file.delete()) removed = true }
        if (removed) permanentCover.clear()
    }

    private fun trimToBudget(queue: List<Track>, maxBytes: Long): Long {
        var used = 0L
        var removed = false
        for (track in queue) {
            val file = audioFile(track.id)
            if (!file.isFile) continue
            val size = file.length()
            if (used + size <= maxBytes) {
                used += size
            } else {
                if (file.delete()) removed = true
            }
        }
        if (removed) refreshOfflineAudio()
        return used
    }

    private fun audioFile(trackId: String): File = File(audioDir, audioFileName(trackId))

    private fun temporaryAudioFile(trackId: String): File =
        File(audioDir, audioFileName(trackId) + ".part")

    private fun coverFile(coverArtId: String): File = File(coverDir, coverFileName(coverArtId))

    private fun audioFileName(trackId: String): String {
        audioNames[trackId]?.let { return it }
        if (audioNames.size >= NAME_CACHE_LIMIT) audioNames.clear()
        return (digest(trackId) + ".audio").also { audioNames[trackId] = it }
    }

    private fun coverFileName(coverArtId: String): String {
        coverNames[coverArtId]?.let { return it }
        if (coverNames.size >= NAME_CACHE_LIMIT) coverNames.clear()
        return (digest(coverArtId) + ".cover").also { coverNames[coverArtId] = it }
    }

    private fun ensureDirectories() {
        audioDir.mkdirs()
        coverDir.mkdirs()
    }

    private fun cleanupTemporary() {
        audioDir.listFiles()?.forEach { file -> if (file.name.endsWith(".part")) file.delete() }
        coverDir.listFiles()?.forEach { file -> if (file.name.endsWith(".part")) file.delete() }
    }

    private fun deleteChildren(directory: File) {
        directory.listFiles()?.forEach { it.deleteRecursively() }
    }

    private suspend fun readPermanentCover(coverArtId: String, size: Int): Bitmap? {
        if (coverArtId in noPermanentCover) return null
        return withContext(Dispatchers.IO) {
            val file = coverFile(coverArtId)
            if (coverArtId !in permanentCover) {
                if (!file.isFile || file.length() <= 0L) {
                    rememberNoPermanentCover(coverArtId)
                    return@withContext null
                }
                rememberPermanentCover(coverArtId)
            }
            val target = size.coerceIn(1, PERMANENT_COVER_PIXELS)
            val bitmap = try {
                withContext(CoverDecodeDispatcher) { decodeCover(file, target) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (bitmap == null) {
                file.delete()
                rememberNoPermanentCover(coverArtId)
                return@withContext null
            }
            bitmap
        }
    }

    private fun rememberNoPermanentCover(coverArtId: String) {
        permanentCover -= coverArtId
        if (noPermanentCover.size >= NO_PERMANENT_COVER_LIMIT) noPermanentCover.clear()
        noPermanentCover += coverArtId
    }

    private fun rememberPermanentCover(coverArtId: String) {
        if (permanentCover.size >= NO_PERMANENT_COVER_LIMIT) permanentCover.clear()
        permanentCover += coverArtId
    }

    private suspend fun savePermanentCover(coverArtId: String, bitmap: Bitmap): Boolean {
        ensureDirectories()
        return withContext(CoverEncodeDispatcher) {
            coverWriteLock.withLock {
                val target = coverFile(coverArtId)
                if (target.isFile && target.length() > 0) {
                    noPermanentCover -= coverArtId
                    rememberPermanentCover(coverArtId)
                    return@withLock true
                }
                val temp = File(coverDir, target.name + ".part")
                try {
                    FileOutputStream(temp).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, out)
                    }
                    if (target.exists()) target.delete()
                    val saved = temp.renameTo(target)
                    if (saved) {
                        noPermanentCover -= coverArtId
                        rememberPermanentCover(coverArtId)
                    }
                    saved
                } catch (e: CancellationException) {
                    temp.delete()
                    throw e
                } catch (e: Exception) {
                    temp.delete()
                    false
                }
            }
        }
    }

    private fun encodeConfig(): String = config.joinToString("\n") { (list, limit) ->
        "${encodeList(list)}|$limit"
    }

    private fun readConfig(): List<Pair<AbstractList<*>, Int>> {
        val raw = prefs.getString(KEY_LISTS, null) ?: return emptyList()
        if (raw.isEmpty()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size < 2) return@mapNotNull null
            val limit = parts.last().toIntOrNull() ?: return@mapNotNull null
            val list = decodeList(parts.dropLast(1)) ?: return@mapNotNull null
            list to limit
        }
    }

    private fun encodeList(list: AbstractList<*>): String = when (list) {
        TrackList.Empty -> "TE"
        is TrackList.Album -> "TA|${encodeText(list.albumId)}"
        is TrackList.Playlist -> "TP|${encodeText(list.playlistId)}"
        is TrackList.Library ->
            "TL|${encodeText(list.sortType.name)}|${encodeText(list.sortOrder.name)}|${encodeText(list.query)}"
        is AlbumList.Artist -> "AA|${encodeText(list.artistId)}"
        is AlbumList.Library ->
            "AL|${encodeText(list.sortType.name)}|${encodeText(list.sortOrder.name)}|${encodeText(list.query)}"
        is ArtistList.Library ->
            "RL|${encodeText(list.sortType.name)}|${encodeText(list.sortOrder.name)}|${encodeText(list.query)}"
        PlaylistList -> "P"
    }

    private fun decodeList(parts: List<String>): AbstractList<*>? = when (parts.firstOrNull()) {
        "TE" -> TrackList.Empty
        "TA" -> parts.getOrNull(1)?.let(::decodeText)?.let(TrackList::Album)
        "TP" -> parts.getOrNull(1)?.let(::decodeText)?.let(TrackList::Playlist)
        "TL" -> decodeLibrary(parts) { type, order, query -> TrackList.Library(type, order, query) }
        "AA" -> parts.getOrNull(1)?.let(::decodeText)?.let(AlbumList::Artist)
        "AL" -> decodeLibrary(parts) { type, order, query -> AlbumList.Library(type, order, query) }
        "RL" -> decodeLibrary(parts) { type, order, query -> ArtistList.Library(type, order, query) }
        "P" -> PlaylistList
        else -> null
    }

    private inline fun <T> decodeLibrary(
        parts: List<String>,
        factory: (SortType, SortOrder, String) -> T,
    ): T? {
        val type = parts.getOrNull(1)?.let(::decodeText)?.let { runCatching { SortType.valueOf(it) }.getOrNull() }
            ?: return null
        val order = parts.getOrNull(2)?.let(::decodeText)?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() }
            ?: return null
        val query = parts.getOrNull(3)?.let(::decodeText) ?: ""
        return factory(type, order, query)
    }

    private fun encodeText(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray())

    private fun decodeText(value: String): String? = runCatching {
        String(Base64.getUrlDecoder().decode(value))
    }.getOrNull()

    private fun digest(value: String): String =
        HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))

    private fun bytesToMegabytes(bytes: Long): Int {
        if (bytes <= 0) return 0
        return ((bytes + BYTES_PER_MB - 1) / BYTES_PER_MB).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private class ResolvedList(val list: AbstractList<*>, val items: List<PlannedItem>) {
        var owned: List<Track> = emptyList()
    }

    private data class PlannedItem(
        val coverArt: String,
        val extraCovers: List<String>,
        val tracks: List<Track>,
    )

    private companion object {
        val IDLE = Triple<Track?, Int, Int>(null, 0, 0)
        val HEX: HexFormat = HexFormat.of()
    }
}

private class HttpAudioFetcher : AudioFetcher {

    override suspend fun fetch(url: String, target: File, maxBytes: Long): FetchResult =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", "NativeMusicClient")
                if (connection.responseCode !in 200..299) return@withContext FetchResult.Failed
                val expected = connection.contentLengthLong
                if (expected > maxBytes) return@withContext FetchResult.TooLarge
                var total = 0L
                connection.inputStream.use { input ->
                    target.outputStream().buffered().use { output ->
                        val buffer = ByteArray(COPY_BUFFER)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > maxBytes) return@withContext FetchResult.TooLarge
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (expected >= 0 && total != expected) FetchResult.Failed
                else FetchResult.Success(total)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FetchResult.Failed
            } finally {
                connection?.disconnect()
            }
        }
}

private fun okHttpCoverLoader(context: Context, diskCacheBytes: Long): CoverLoader {
    val client = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .dispatcher(
            Dispatcher().apply {
                maxRequests = COVER_MAX_REQUESTS
                maxRequestsPerHost = COVER_MAX_REQUESTS_PER_HOST
            }
        )
        .connectionPool(
            ConnectionPool(COVER_MAX_REQUESTS_PER_HOST, COVER_KEEP_ALIVE_MINUTES, TimeUnit.MINUTES)
        )
        .build()
    val cache = CoverByteCache(File(context.filesDir, CACHE_DIRECTORY), diskCacheBytes)
    val downloads = CoverDownloads(client, cache)
    return { url, size ->
        val pixels = size.coerceAtLeast(1)
        val cached = cache.cached(url)
        val file = cached ?: downloads.file(url)
        if (file == null) {
            Log.w(TAG, "cover ($pixels px) failed: no bytes")
            null
        } else {
            val decoded = try {
                withContext(CoverDecodeDispatcher) { decodeCover(file, pixels) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (decoded == null) {
                if (cached == null) file.delete()
                Log.w(TAG, "cover ($pixels px) unreadable")
            }
            decoded
        }
    }
}

private class CoverDownloads(private val client: OkHttpClient, private val cache: CoverByteCache) {

    private val running = ConcurrentHashMap<String, CompletableDeferred<File?>>()

    suspend fun file(url: String): File? {
        cache.cached(url)?.let { return it }
        val mine = CompletableDeferred<File?>()
        val existing = running.putIfAbsent(url, mine)
        if (existing != null) return existing.await()
        val file = try {
            download(url)
        } catch (e: CancellationException) {
            mine.complete(null)
            running.remove(url, mine)
            throw e
        }
        mine.complete(file)
        running.remove(url, mine)
        return file
    }

    private suspend fun download(url: String): File? {
        repeat(DOWNLOAD_ATTEMPTS) { attempt ->
            val target = cache.file(url)
            if (downloadCover(client, url, target)) {
                cache.added(url, target)
                return target
            }
            if (attempt == DOWNLOAD_ATTEMPTS - 1) return null
        }
        return null
    }

    private companion object {
        const val DOWNLOAD_ATTEMPTS = 2
    }
}

private val COVER_DECODE_THREADS: Int =
    (Runtime.getRuntime().availableProcessors() - 1).coerceIn(2, 4)

private const val COVER_ENCODE_THREADS = 1

private val CoverDecodeDispatcher: CoroutineDispatcher =
    workerDispatcher("cover-decode", COVER_DECODE_THREADS)

private val CoverEncodeDispatcher: CoroutineDispatcher =
    workerDispatcher("cover-encode", COVER_ENCODE_THREADS)

private fun workerDispatcher(name: String, threads: Int): CoroutineDispatcher =
    Executors.newFixedThreadPool(threads) { runnable ->
        Thread(runnable, name).apply {
            isDaemon = true
            runCatching {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT)
            }
        }
    }.asCoroutineDispatcher()

private fun decodeCover(file: File, targetPixels: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= 0) return null
    val options = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        if (longest > targetPixels) {
            inScaled = true
            inDensity = longest
            inTargetDensity = targetPixels
        }
    }
    val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
    val decodedLongest = maxOf(decoded.width, decoded.height)
    if (decodedLongest <= (targetPixels * 1.25f).toInt().coerceAtLeast(targetPixels)) {
        return decoded.also { it.prepareToDraw() }
    }
    val scale = targetPixels.toFloat() / decodedLongest
    val width = (decoded.width * scale).roundToInt().coerceAtLeast(1)
    val height = (decoded.height * scale).roundToInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(decoded, width, height, true)
    if (scaled !== decoded) decoded.recycle()
    return scaled.also { it.prepareToDraw() }
}

private suspend fun downloadCover(client: OkHttpClient, url: String, target: File): Boolean {
    val call = client.newCall(Request.Builder().url(url).build())
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation {
            Log.d(TAG, "cover cancelled: $url")
            call.cancel()
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resume(false)
            }

            override fun onResponse(call: Call, response: Response) {
                val written = response.use { body ->
                    if (!body.isSuccessful) return@use false
                    val part = File(target.path + ".part")
                    try {
                        target.parentFile?.mkdirs()
                        body.body.byteStream().use { input ->
                            part.outputStream().buffered().use { output ->
                                val buffer = ByteArray(COPY_BUFFER)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                }
                            }
                        }
                        if (part.renameTo(target) && target.length() > 0L) {
                            true
                        } else {
                            part.delete()
                            false
                        }
                    } catch (e: Exception) {
                        part.delete()
                        false
                    }
                }
                if (continuation.isActive) continuation.resume(written)
            }
        })
    }
}

private fun cacheKey(value: String): String =
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))

private class CoverByteCache(private val dir: File, private val maxBytes: Long) {

    private var total = UNKNOWN_BYTES

    private val filesByUrl = ConcurrentHashMap<String, File>()

    fun file(url: String): File {
        filesByUrl[url]?.let { return it }
        if (filesByUrl.size >= URL_CACHE_LIMIT) filesByUrl.clear()
        return File(dir, cacheKey(url) + ".bytes").also { filesByUrl[url] = it }
    }

    private val present = ConcurrentHashMap.newKeySet<String>()

    fun cached(url: String): File? {
        val file = file(url)
        if (url in present) return file
        if (!file.isFile || file.length() <= 0L) return null
        if (present.size >= URL_CACHE_LIMIT) present.clear()
        present += url
        return file
    }

    @Synchronized
    fun added(url: String, target: File) {
        present += url
        if (total != UNKNOWN_BYTES) total += target.length()
        if (total == UNKNOWN_BYTES || total > maxBytes) evict(target)
    }

    private fun evict(current: File) {
        total = files().sumOf { it.length() }
        if (total <= maxBytes) return
        val floor = maxBytes - maxBytes / 10
        var removed = false
        for (file in files().sortedBy { it.lastModified() }) {
            if (total <= floor) break
            if (file == current) continue
            val size = file.length()
            if (file.delete()) {
                total -= size
                removed = true
            }
        }
        if (removed) present.clear()
    }

    private fun files(): List<File> =
        dir.listFiles()?.filter { it.name.endsWith(".bytes") } ?: emptyList()

    private companion object {
        const val UNKNOWN_BYTES = Long.MIN_VALUE
        const val URL_CACHE_LIMIT = 4_096
    }
}
