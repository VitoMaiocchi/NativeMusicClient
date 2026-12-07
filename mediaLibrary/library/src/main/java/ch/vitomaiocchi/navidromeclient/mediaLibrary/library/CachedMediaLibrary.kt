/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
MediaLibrary implementation combining remote, cache, covers and offline audio, including the offline planner.
*/

@file:OptIn(
    kotlinx.coroutines.ExperimentalCoroutinesApi::class,
    kotlinx.coroutines.FlowPreview::class,
)

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.CoverStore
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LibraryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.OfflineAudio
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Change
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.min
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CachedMediaLibrary(
    context: Context,
    private val remote: RemoteLibrary,
    private val cache: LibraryCache,
    private val covers: CoverStore,
    private val offlineAudio: OfflineAudio,
) : MediaLibrary {
    private val appContext = context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val trackCache = LruCacheMap<String, Track>(5_000)
    private val albumCache = LruCacheMap<String, Album>(2_000)
    private val artistCache = LruCacheMap<String, Artist>(1_000)
    private val playlistCache = LruCacheMap<String, Playlist>(200)
    private val trackSizes = LruCacheMap<String, Long>(5_000)
    private val listStates = LruCacheMap<AbstractList<*>, ListState<*>>(50)

    private val confirmedAt = ConcurrentHashMap<String, Long>()
    private val itemChanges = MutableSharedFlow<Set<String>>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val subscriberCount = MutableStateFlow(0)

    private val scrobbleLock = Mutex()
    private val pendingScrobbles = ArrayList<Pair<String, Duration>>()

    private val planSnapshot = MutableStateFlow(PlanSnapshot(emptyList()))
    private val configLock = Any()
    private val plannerMutex = Mutex()
    @Volatile
    private var latestConfig = OfflineConfigPlan(emptyList(), 0)

    @Volatile
    private var lastPlannerAt = 0L

    @Volatile
    private var plannerJob: Job? = null

    @Volatile
    private var configSet = false

    @Volatile
    private var configLoaded = false

    @Volatile
    private var lastStarred = StarredKey(emptySet(), emptySet(), emptySet())

    private val androidParts: AndroidParts? by lazy {
        runCatching {
            AndroidParts(
                OfflineConfigStore(appContext),
                ForegroundWatcher(appContext) {
                    scope.launch { onForeground() }
                },
            )
        }.getOrNull()
    }

    init {
        runCatching { androidParts?.foreground?.register() }
        scope.launch {
            val store = androidParts?.config ?: return@launch
            val loaded = runCatching { store.load() }.getOrNull() ?: return@launch
            synchronized(configLock) {
                if (!configSet) latestConfig = loaded
                configLoaded = true
            }
            if (!configSet) requestPlan(force = true)
        }
        scope.launch {
            cache.changes.collect { change -> onCacheChange(change) }
        }
        scope.launch {
            remote.connection.collect { connection ->
                if (connection == Connection.ONLINE) onOnline()
            }
        }
        scope.launch {
            remote.connection.first { it == Connection.ONLINE }
            fetchStarredSafely()
        }
        scope.launch { starredLoop() }
    }

    override val connection: StateFlow<Connection> get() = remote.connection
    override val offlineTracks: StateFlow<Set<String>> get() = offlineAudio.offlineTracks

    override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> =
        stateFor(list).observable.counted()

    override fun getTrack(id: String): Flow<Track?> = itemFlow(
        ItemKind.TRACK,
        id,
        { cache.track(id) },
        { remote.track(id) },
        { cache.putTracks(listOf(it)) },
        ::rememberTrack,
    ).counted()

    override fun getAlbum(id: String): Flow<Album?> = itemFlow(
        ItemKind.ALBUM,
        id,
        { cache.album(id) },
        { remote.album(id)?.album },
        { cache.putAlbums(listOf(it)) },
        ::rememberAlbum,
    ).counted()

    override fun getArtist(id: String): Flow<Artist?> = itemFlow(
        ItemKind.ARTIST,
        id,
        { cache.artist(id) },
        { remote.artist(id)?.artist },
        { cache.putArtists(listOf(it)) },
        ::rememberArtist,
    ).counted()

    override fun getPlaylist(id: String): Flow<Playlist?> = itemFlow(
        ItemKind.PLAYLIST,
        id,
        { cache.playlist(id) },
        { remote.playlist(id)?.playlist },
        { cache.putPlaylists(listOf(it)) },
        ::rememberPlaylist,
    ).counted()

    override suspend fun <T : MediaItem> refresh(list: AbstractList<T>): Boolean {
        var ok = true
        val state = stateFor(list)
        try {
            state.refreshFromServer()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ok = false
        }
        try {
            fetchStarredOrThrow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ok = false
        }
        return ok
    }

    override suspend fun scrobble(track: Track, timestamp: Duration) {
        try {
            remote.scrobble(track.id, timestamp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            scrobbleLock.withLock { pendingScrobbles += track.id to timestamp }
        }
    }

    override suspend fun setRating(item: MediaItem, rating: Int) {
        val oldRating = when (item) {
            is Track -> cache.track(item.id)?.userRating ?: item.userRating
            is Album -> cache.album(item.id)?.userRating ?: item.userRating
            is Artist -> cache.artist(item.id)?.userRating ?: 0
            is Playlist -> 0
        }
        cache.setRating(item.id, rating)
        try {
            remote.setRating(item.id, rating)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cache.setRating(item.id, oldRating)
            throw e
        }
    }

    override suspend fun setStarred(item: MediaItem, starred: Boolean) {
        val oldStarred = when (item) {
            is Track -> cache.track(item.id)?.starredAt != null
            is Album -> cache.album(item.id)?.starredAt != null
            is Artist -> cache.artist(item.id)?.starredAt != null
            is Playlist -> false
        }
        cache.setStarred(item.id, starred)
        try {
            remote.setStarred(item.id, starred)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cache.setStarred(item.id, oldStarred)
            throw e
        }
    }

    override fun coverArt(coverArtId: String, size: Int): Entry<CoverArt> =
        covers.coverArt(coverArtId, size)

    override suspend fun audioSource(track: Track): AudioSource =
        offlineAudio.audioSource(track.id)

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) {
        val plan = OfflineConfigPlan(sizes.toList(), globalMax)
        synchronized(configLock) {
            configSet = true
            configLoaded = true
            latestConfig = plan
        }
        scope.launch {
            runCatching { androidParts?.config?.save(plan) }
        }
        requestPlan(force = true)
    }

    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> = flow {
        var lastComputed = 0L
        combine(planSnapshot, offlineAudio.offlineTracks) { plan, offline -> plan to offline }
            .conflate()
            .collect { (plan, offline) ->
                val now = System.currentTimeMillis()
                val wait = 1_000L - (now - lastComputed)
                if (wait > 0) delay(wait)
                lastComputed = System.currentTimeMillis()
                emit(computeOfflineSizes(plan, offline))
            }
    }.flowOn(Dispatchers.Default).counted()

    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        offlineAudio.progress.mapLatest { progress ->
            val track = progress.current?.let { id ->
                memoryItem(ItemKind.TRACK, id) as? Track ?: itemFromCache(ItemKind.TRACK, id) as? Track
            }
            Triple(track, progress.done, progress.total)
        }.flowOn(Dispatchers.Default).counted()

    private fun <T> Flow<T>.counted(): Flow<T> =
        onStart { subscriberCount.update { it + 1 } }
            .onCompletion { subscriberCount.update { it - 1 } }

    private fun <T : MediaItem> stateFor(list: AbstractList<T>): ListState<T> =
        stateAny(list) as ListState<T>

    private fun stateAny(list: AbstractList<*>): ListState<*> =
        listStates.getOrPut(list) { ListState(list, kindOf(list)) }

    private fun kindOf(list: AbstractList<*>): ItemKind = when (list) {
        is TrackList -> ItemKind.TRACK
        is AlbumList -> ItemKind.ALBUM
        is ArtistList -> ItemKind.ARTIST
        PlaylistList -> ItemKind.PLAYLIST
    }

    private fun memoryItem(kind: ItemKind, id: String): MediaItem? = when (kind) {
        ItemKind.TRACK -> trackCache.get(id)
        ItemKind.ALBUM -> albumCache.get(id)
        ItemKind.ARTIST -> artistCache.get(id)
        ItemKind.PLAYLIST -> playlistCache.get(id)
    }

    private suspend fun itemById(kind: ItemKind, id: String): MediaItem? =
        memoryItem(kind, id) ?: itemFromCache(kind, id)

    private suspend fun itemFromCache(kind: ItemKind, id: String): MediaItem? = when (kind) {
        ItemKind.TRACK -> cache.track(id)?.let(::rememberTrack)
        ItemKind.ALBUM -> cache.album(id)?.let(::rememberAlbum)
        ItemKind.ARTIST -> cache.artist(id)?.let(::rememberArtist)
        ItemKind.PLAYLIST -> cache.playlist(id)?.let(::rememberPlaylist)
    }

    private suspend fun loadCacheItems(kind: ItemKind, ids: List<String>): List<MediaItem?> =
        when (kind) {
            ItemKind.TRACK -> cache.tracks(ids).map { it?.let(::rememberTrack) }
            ItemKind.ALBUM -> ids.map { id -> cache.album(id)?.let(::rememberAlbum) }
            ItemKind.ARTIST -> ids.map { id -> cache.artist(id)?.let(::rememberArtist) }
            ItemKind.PLAYLIST -> ids.map { id -> cache.playlist(id)?.let(::rememberPlaylist) }
        }

    private fun rememberTrack(lib: LibTrack): Track {
        trackSizes.putIfChanged(lib.id, lib.size ?: 0L)
        return trackCache.putIfChanged(
            lib.id,
            Track(
                id = lib.id,
                coverArt = lib.coverArt,
                title = lib.title,
                artist = lib.artist,
                artistId = lib.artistId,
                albumId = lib.albumId,
                userRating = lib.userRating,
                duration = lib.duration,
                starred = lib.starredAt != null,
            ),
        )
    }

    private fun rememberAlbum(lib: LibAlbum): Album = albumCache.putIfChanged(
        lib.id,
        Album(
            id = lib.id,
            coverArt = lib.coverArt,
            name = lib.name,
            artist = lib.artist,
            artistId = lib.artistId,
            userRating = lib.userRating,
            starred = lib.starredAt != null,
        ),
    )

    private fun rememberArtist(lib: LibArtist): Artist = artistCache.putIfChanged(
        lib.id,
        Artist(
            id = lib.id,
            coverArt = lib.coverArt,
            name = lib.name,
            userRating = lib.userRating,
            starred = lib.starredAt != null,
        ),
    )

    private fun rememberPlaylist(lib: LibPlaylist): Playlist = playlistCache.putIfChanged(
        lib.id,
        Playlist(
            id = lib.id,
            coverArt = lib.coverArt,
            name = lib.name,
            songCount = lib.songCount,
            duration = lib.duration,
        ),
    )

    private fun <L, D : MediaItem> itemFlow(
        kind: ItemKind,
        id: String,
        readCache: suspend () -> L?,
        remoteFetch: suspend () -> L?,
        putCache: suspend (L) -> Unit,
        remember: (L) -> D,
    ): Flow<D?> = flow {
        var current: D? = memoryItem(kind, id) as? D ?: readCache()?.let(remember)
        emit(current)
        if (isItemStale(kind, id)) {
            try {
                val fetched = remoteFetch()
                confirm(kind, id)
                if (fetched == null) {
                    current = null
                    emit(null)
                } else {
                    putCache(fetched)
                    current = remember(fetched)
                    emit(current)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Unit
            }
        }
        itemChanges.filter { id in it }.collect {
            val next = itemById(kind, id) as? D
            if (next != current) {
                current = next
                emit(next)
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private fun confirm(kind: ItemKind, id: String) {
        confirmedAt[confirmKey(kind, id)] = System.currentTimeMillis()
    }

    private fun confirmItems(kind: ItemKind, ids: Collection<String>) {
        val now = System.currentTimeMillis()
        for (id in ids) confirmedAt[confirmKey(kind, id)] = now
    }

    private fun isItemStale(kind: ItemKind, id: String): Boolean {
        val last = confirmedAt[confirmKey(kind, id)] ?: 0L
        return System.currentTimeMillis() - last > ITEM_TTL_MS
    }

    private fun confirmKey(kind: ItemKind, id: String): String = "${kind.name}:$id"

    private suspend fun onCacheChange(change: Change) {
        if (change.lists.isNotEmpty()) {
            for (list in change.lists) listStates.get(list)?.onCacheListChanged()
        }
        if (change.items.isEmpty()) return
        val changed = HashSet<String>()
        for (id in change.items) {
            var found = false
            cache.track(id)?.let { rememberTrack(it); found = true }
            cache.album(id)?.let { rememberAlbum(it); found = true }
            cache.artist(id)?.let { rememberArtist(it); found = true }
            cache.playlist(id)?.let { rememberPlaylist(it); found = true }
            if (found) changed += id
        }
        if (changed.isEmpty()) return
        itemChanges.tryEmit(changed)
        for (state in listStates.values()) {
            if (state.containsAny(changed)) state.requestRebuild()
        }
    }

    private suspend fun starredLoop() {
        while (true) {
            subscriberCount.first { it > 0 }
            remote.connection.first { it == Connection.ONLINE }
            fetchStarredSafely()
            delay(STARRED_INTERVAL_MS)
        }
    }

    private suspend fun fetchStarredSafely() {
        try {
            fetchStarredOrThrow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Unit
        }
    }

    private suspend fun fetchStarredOrThrow() {
        val starred = remote.starred()
        cache.putTracks(starred.tracks)
        cache.putAlbums(starred.albums)
        cache.putArtists(starred.artists)
        val trackIds = starred.tracks.mapTo(HashSet()) { it.id }
        val albumIds = starred.albums.mapTo(HashSet()) { it.id }
        val artistIds = starred.artists.mapTo(HashSet()) { it.id }
        cache.replaceStarred(trackIds, albumIds, artistIds)
        confirmItems(ItemKind.TRACK, trackIds)
        confirmItems(ItemKind.ALBUM, albumIds)
        confirmItems(ItemKind.ARTIST, artistIds)
        val next = StarredKey(trackIds, albumIds, artistIds)
        if (next != lastStarred) {
            lastStarred = next
            for (state in listStates.values()) {
                if (state.isStarredSorted) state.revalidateLoadedPages()
            }
        }
    }

    private suspend fun onOnline() {
        for (state in listStates.values()) {
            if (state.hasSubscribers) state.onForegroundRevalidate()
        }
        requestPlan(force = false)
        retryScrobbles()
    }

    private suspend fun onForeground() {
        for (state in listStates.values()) {
            if (state.hasSubscribers) state.onForegroundRevalidate()
        }
        fetchStarredSafely()
    }

    private suspend fun retryScrobbles() {
        val pending = scrobbleLock.withLock {
            val copy = pendingScrobbles.toList()
            pendingScrobbles.clear()
            copy
        }
        for ((id, timestamp) in pending) {
            try {
                remote.scrobble(id, timestamp)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                scrobbleLock.withLock { pendingScrobbles += id to timestamp }
            }
        }
    }

    private fun requestPlan(force: Boolean) {
        if (!configLoaded) return
        val now = System.currentTimeMillis()
        if (!force && now - lastPlannerAt < PLANNER_INTERVAL_MS) return
        lastPlannerAt = now
        plannerJob?.cancel()
        plannerJob = scope.launch {
            plannerMutex.withLock { runPlanner(latestConfig) }
        }
    }

    private suspend fun runPlanner(config: OfflineConfigPlan) {
        val planned = ArrayList<PlannedList>()
        val orderedIds = LinkedHashSet<String>()
        val coverIds = LinkedHashSet<String>()
        for ((list, count) in config.sizes) {
            if (count <= 0) {
                planned += PlannedList(list, emptyList())
                continue
            }
            val items = resolvePlanList(list, count, orderedIds, coverIds)
            planned += PlannedList(list, items)
        }
        offlineAudio.setOfflineSet(orderedIds.toList(), config.globalMax)
        covers.pin(coverIds)
        planSnapshot.value = PlanSnapshot(planned)
    }

    private suspend fun resolvePlanList(
        list: AbstractList<*>,
        count: Int,
        orderedIds: LinkedHashSet<String>,
        coverIds: LinkedHashSet<String>,
    ): List<PlanItem> = when (list) {
        is TrackList -> {
            planTracks(list, count, orderedIds, coverIds)
        }
        is AlbumList -> {
            val albums = planItems(list, count)
            albums.map { item ->
                val album = item as Album
                if (album.coverArt.isNotBlank()) coverIds += album.coverArt
                val tracks = planAlbumTracks(album.id, orderedIds, coverIds)
                PlanItem(tracks)
            }
        }
        is ArtistList -> {
            val artists = planItems(list, count)
            artists.map { item ->
                val artist = item as Artist
                if (artist.coverArt.isNotBlank()) coverIds += artist.coverArt
                val tracks = ArrayList<PlanTrack>()
                for (album in planArtistAlbums(artist.id)) {
                    if (album.coverArt.isNotBlank()) coverIds += album.coverArt
                    tracks += planAlbumTracks(album.id, orderedIds, coverIds)
                }
                PlanItem(tracks)
            }
        }
        PlaylistList -> {
            val playlists = planItems(list, count)
            playlists.map { item ->
                val playlist = item as Playlist
                if (playlist.coverArt.isNotBlank()) coverIds += playlist.coverArt
                PlanItem(planPlaylistTracks(playlist.id, orderedIds, coverIds))
            }
        }
    }

    private suspend fun planTracks(
        list: AbstractList<*>,
        count: Int,
        orderedIds: LinkedHashSet<String>,
        coverIds: LinkedHashSet<String>,
    ): List<PlanItem> {
        val tracks = planItems(list, count)
        return tracks.map { item ->
            val track = item as Track
            if (track.coverArt.isNotBlank()) coverIds += track.coverArt
            orderedIds += track.id
            PlanItem(listOf(planTrack(track.id)))
        }
    }

    private suspend fun planAlbumTracks(
        albumId: String,
        orderedIds: LinkedHashSet<String>,
        coverIds: LinkedHashSet<String>,
    ): List<PlanTrack> =
        planTracks(TrackList.Album(albumId), Int.MAX_VALUE, orderedIds, coverIds)
            .flatMap { it.tracks }

    private suspend fun planArtistAlbums(artistId: String): List<Album> =
        planItems(AlbumList.Artist(artistId), Int.MAX_VALUE).map { it as Album }

    private suspend fun planPlaylistTracks(
        playlistId: String,
        orderedIds: LinkedHashSet<String>,
        coverIds: LinkedHashSet<String>,
    ): List<PlanTrack> =
        planTracks(TrackList.Playlist(playlistId), Int.MAX_VALUE, orderedIds, coverIds)
            .flatMap { it.tracks }

    private suspend fun planItems(list: AbstractList<*>, count: Int): List<MediaItem> {
        val state = stateAny(list)
        return state.ensureItems(count)
    }

    private suspend fun planTrack(id: String): PlanTrack {
        val size = trackSizes.get(id) ?: cache.track(id)?.size ?: 0L
        return PlanTrack(id, size)
    }

    private fun computeOfflineSizes(
        plan: PlanSnapshot,
        offline: Set<String>,
    ): List<Triple<AbstractList<*>, Int, Int>> {
        val counted = HashSet<String>()
        val result = ArrayList<Triple<AbstractList<*>, Int, Int>>(plan.lists.size)
        for (planned in plan.lists) {
            var downloadedItems = 0
            var bytes = 0L
            for (item in planned.items) {
                if (item.tracks.isNotEmpty() && item.tracks.all { it.id in offline }) {
                    downloadedItems++
                }
                for (track in item.tracks) {
                    if (track.id in offline && counted.add(track.id)) bytes += track.size
                }
            }
            result += Triple(planned.list, downloadedItems, (bytes / MEGABYTE).toInt())
        }
        return result
    }

    private suspend fun <R> attempt(block: suspend () -> R): R? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private inner class ListState<T : MediaItem>(
        val list: AbstractList<T>,
        private val kind: ItemKind,
    ) {
        private val dataLock = Any()
        private val pageLock = Any()
        private val initialMutex = Mutex()
        private val rebuildChannel = Channel<Unit>(Channel.CONFLATED)
        private val pages = HashMap<Int, Deferred<Unit>>()
        private val fetchLocks = ConcurrentHashMap<Int, Mutex>()
        private val revalidating = ConcurrentHashMap.newKeySet<Int>()
        private val loadedPages = ConcurrentHashMap.newKeySet<Int>()
        private val loadedIds = ConcurrentHashMap.newKeySet<String>()

        private var total = 0
        private var totalKnown = false
        private var ids = arrayOfNulls<String>(0)
        private var fetchedAt = LongArray(0)

        private var initialized = false
        private var lastBuildAt = 0L
        private var lastEmitted: Snapshot? = null

        private val snapshots = MutableSharedFlow<LazyList<T>>(
            replay = 1,
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

        private val isSinglePageList =
            list is TrackList.Album ||
                list is TrackList.Playlist ||
                list is AlbumList.Artist ||
                list is PlaylistList

        val isStarredSorted: Boolean = when (list) {
            is TrackList.Library -> list.sortType == SortType.STARRED_DATE
            is AlbumList.Library -> list.sortType == SortType.STARRED_DATE
            is ArtistList.Library -> list.sortType == SortType.STARRED_DATE
            else -> false
        }

        private val upstream = flow<LazyList<T>> {
            ensureInitial()
            emitAll(snapshots)
        }

        private val flow: SharedFlow<LazyList<T>> = upstream.shareIn(
            scope,
            SharingStarted.WhileSubscribed(5_000),
            replay = 1,
        )

        private val listSubscribers = MutableStateFlow(0)

        val hasSubscribers: Boolean
            get() = listSubscribers.value > 0

        val observable: Flow<LazyList<T>> = flow
            .onStart { listSubscribers.update { it + 1 } }
            .onCompletion { listSubscribers.update { it - 1 } }

        init {
            scope.launch {
                for (unit in rebuildChannel) {
                    val wait = BUILD_INTERVAL_MS - (System.currentTimeMillis() - lastBuildAt)
                    if (wait > 0) delay(wait)
                    lastBuildAt = System.currentTimeMillis()
                    val next = buildSnapshot()
                    if (isSameAsLast(next)) continue
                    lastEmitted = next
                    snapshots.tryEmit(next)
                }
            }
        }

        private suspend fun ensureInitial() {
            initialMutex.withLock {
                if (initialized) {
                    if (isPageStale(0)) scheduleRevalidate(0)
                    return
                }
                try {
                    loadInitial()
                    initialized = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    initialized = true
                    setEmptyNow()
                }
                val next = buildSnapshot()
                if (!isSameAsLast(next)) {
                    lastEmitted = next
                    snapshots.tryEmit(next)
                }
                if (isPageStale(0)) scheduleRevalidate(0)
            }
        }

        private suspend fun loadInitial() {
            if (list == TrackList.Empty) {
                setEmptyNow()
                return
            }
            val info = attempt { cache.listInfo(list) }
            if (info != null) {
                val page = attempt { cache.listPage(list, 0, PAGE_SIZE) }
                    ?: List(PAGE_SIZE) { null }
                val present = page.filterNotNull()
                if (present.isNotEmpty()) attempt { loadCacheItems(kind, present) }
                applyPage(0, page, info.total, null)
            } else {
                try {
                    fetchServer(0)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    setEmptyNow()
                }
            }
        }

        private suspend fun ensurePage(page: Int) {
            if (page < 0) return
            val deferred = synchronized(pageLock) {
                pages[page] ?: run {
                    val next = scope.async { doLoadPage(page) }
                    pages[page] = next
                    next.invokeOnCompletion {
                        synchronized(pageLock) {
                            if (pages[page] === next) pages.remove(page)
                        }
                    }
                    next
                }
            }
            try {
                deferred.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Unit
            }
        }

        private suspend fun doLoadPage(page: Int) {
            if (list == TrackList.Empty) {
                setEmptyNow()
                return
            }
            if (pageInMemory(page)) {
                if (isPageStale(page)) scheduleRevalidate(page)
                return
            }

            val info = attempt { cache.listInfo(list) }
            if (info != null) {
                val start = page * PAGE_SIZE
                if (start >= info.total) {
                    applyPage(page, emptyList(), info.total, null)
                    if (isPageStale(page)) scheduleRevalidate(page)
                    return
                }
                val cached = attempt { cache.listPage(list, start, PAGE_SIZE) }
                    ?: List(PAGE_SIZE) { null }
                val expected = min(PAGE_SIZE, info.total - start)
                val present = cached.filterNotNull()
                val loaded = if (present.isEmpty()) {
                    emptyList()
                } else {
                    attempt { loadCacheItems(kind, present) } ?: emptyList()
                }
                applyPage(page, cached, info.total, null)
                val complete = expected == 0 ||
                    (cached.take(expected).all { it != null } &&
                        loaded.size == present.size &&
                        loaded.all { it != null })
                if (complete) {
                    scheduleRevalidate(page)
                    return
                }
                fetchServer(page)
                return
            }
            fetchServer(page)
        }

        private fun pageInMemory(page: Int): Boolean {
            val range = synchronized(dataLock) {
                if (!totalKnown) return false
                val start = page * PAGE_SIZE
                if (start >= total) return true
                val end = min(total, start + PAGE_SIZE)
                val result = ArrayList<String>(end - start)
                for (index in start until end) {
                    result += ids[index] ?: return false
                }
                result
            }
            return range.all { memoryItem(kind, it) != null }
        }

        private suspend fun fetchServer(page: Int) {
            val key = effectivePage(page)
            val lock = fetchLocks.getOrPut(key) { Mutex() }
            lock.withLock { fetchServerSerialized(page) }
        }

        private suspend fun fetchServerSerialized(page: Int) {
            when (list) {
                TrackList.Empty -> {
                    setEmptyNow()
                }
                is TrackList.Library -> {
                    val result = remote.tracksPage(list, page * PAGE_SIZE, PAGE_SIZE)
                    cache.putTracks(result.items)
                    result.items.forEach(::rememberTrack)
                    cache.putListPage(list, page * PAGE_SIZE, result.items.map { it.id }, result.total)
                    confirmItems(kind, result.items.map { it.id })
                    applyPage(page, result.items.map { it.id }, result.total, System.currentTimeMillis())
                }
                is TrackList.Album -> {
                    val detail = remote.album(list.albumId)
                    if (detail == null) {
                        cache.clearList(list)
                        setEmptyNow()
                    } else {
                        cache.putAlbums(listOf(detail.album))
                        cache.putTracks(detail.tracks)
                        rememberAlbum(detail.album)
                        detail.tracks.forEach(::rememberTrack)
                        val itemIds = detail.tracks.map { it.id }
                        cache.putListPage(list, 0, itemIds, itemIds.size)
                        confirmItems(kind, itemIds)
                        confirm(ItemKind.ALBUM, detail.album.id)
                        applyPage(0, itemIds, itemIds.size, System.currentTimeMillis())
                    }
                }
                is TrackList.Playlist -> {
                    val detail = remote.playlist(list.playlistId)
                    if (detail == null) {
                        cache.clearList(list)
                        setEmptyNow()
                    } else {
                        cache.putPlaylists(listOf(detail.playlist))
                        cache.putTracks(detail.tracks)
                        rememberPlaylist(detail.playlist)
                        detail.tracks.forEach(::rememberTrack)
                        val itemIds = detail.tracks.map { it.id }
                        cache.putListPage(list, 0, itemIds, itemIds.size)
                        confirmItems(kind, itemIds)
                        confirm(ItemKind.PLAYLIST, detail.playlist.id)
                        applyPage(0, itemIds, itemIds.size, System.currentTimeMillis())
                    }
                }
                is AlbumList.Artist -> {
                    val detail = remote.artist(list.artistId)
                    if (detail == null) {
                        cache.clearList(list)
                        setEmptyNow()
                    } else {
                        cache.putArtists(listOf(detail.artist))
                        cache.putAlbums(detail.albums)
                        rememberArtist(detail.artist)
                        detail.albums.forEach(::rememberAlbum)
                        val itemIds = detail.albums.map { it.id }
                        cache.putListPage(list, 0, itemIds, itemIds.size)
                        confirmItems(kind, itemIds)
                        confirm(ItemKind.ARTIST, detail.artist.id)
                        applyPage(0, itemIds, itemIds.size, System.currentTimeMillis())
                    }
                }
                is AlbumList.Library -> {
                    val result = remote.albumsPage(list, page * PAGE_SIZE, PAGE_SIZE)
                    cache.putAlbums(result.items)
                    result.items.forEach(::rememberAlbum)
                    cache.putListPage(list, page * PAGE_SIZE, result.items.map { it.id }, result.total)
                    confirmItems(kind, result.items.map { it.id })
                    applyPage(page, result.items.map { it.id }, result.total, System.currentTimeMillis())
                }
                is ArtistList.Library -> {
                    val result = remote.artistsPage(list, page * PAGE_SIZE, PAGE_SIZE)
                    cache.putArtists(result.items)
                    result.items.forEach(::rememberArtist)
                    cache.putListPage(list, page * PAGE_SIZE, result.items.map { it.id }, result.total)
                    confirmItems(kind, result.items.map { it.id })
                    applyPage(page, result.items.map { it.id }, result.total, System.currentTimeMillis())
                }
                PlaylistList -> {
                    val items = remote.playlists()
                    cache.putPlaylists(items)
                    items.forEach(::rememberPlaylist)
                    val itemIds = items.map { it.id }
                    cache.putListPage(PlaylistList, 0, itemIds, itemIds.size)
                    confirmItems(ItemKind.PLAYLIST, itemIds)
                    applyPage(0, itemIds, itemIds.size, System.currentTimeMillis())
                }
            }
        }

        suspend fun ensureItems(count: Int): List<MediaItem> {
            if (count <= 0) return emptyList()
            val result = ArrayList<MediaItem>(min(count, 500))
            var page = 0
            while (result.size < count) {
                ensurePage(page)
                val (currentTotal, snapshotIds) = synchronized(dataLock) {
                    total to ids.copyOf()
                }
                if (currentTotal <= 0) break
                val start = page * PAGE_SIZE
                if (start >= currentTotal) break
                val end = min(currentTotal, start + PAGE_SIZE)
                for (index in start until end) {
                    if (result.size >= count) break
                    val id = snapshotIds.getOrNull(index) ?: continue
                    val item = itemById(kind, id) ?: continue
                    result += item
                }
                page++
                if (page > currentTotal / PAGE_SIZE + 1) break
            }
            return result
        }

        suspend fun awaitItem(index: Int): T? {
            val page = index / PAGE_SIZE
            ensurePage(page)
            val id = synchronized(dataLock) { ids.getOrNull(index) } ?: return null
            val shouldPrefetch = synchronized(dataLock) {
                index % PAGE_SIZE >= PAGE_SIZE - PREFETCH_DISTANCE && index + 1 < total
            }
            if (shouldPrefetch) {
                scope.launch {
                    try {
                        ensurePage(page + 1)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Unit
                    }
                }
            }
            @Suppress("UNCHECKED_CAST")
            return itemById(kind, id) as T?
        }

        fun containsAny(changed: Set<String>): Boolean =
            changed.any { it in loadedIds }

        fun requestRebuild() {
            rebuildChannel.trySend(Unit)
        }

        fun onForegroundRevalidate() {
            synchronized(dataLock) { fetchedAt = LongArray(0) }
            scheduleRevalidate(0)
        }

        fun revalidateLoadedPages() {
            scope.launch {
                if (isSinglePageList) {
                    try {
                        fetchServer(0)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Unit
                    }
                    return@launch
                }
                val pagesToRefresh = loadedPages.toList().sorted()
                if (pagesToRefresh.isEmpty()) {
                    scheduleRevalidate(0)
                    return@launch
                }
                for (page in pagesToRefresh) {
                    try {
                        fetchServer(page)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Unit
                    }
                }
            }
        }

        suspend fun refreshFromServer() {
            if (list == TrackList.Empty) return
            fetchServer(0)
            requestRebuild()
        }

        suspend fun onCacheListChanged() {
            val info = attempt { cache.listInfo(list) }
            if (info == null) {
                setEmptyNow()
                return
            }
            val pagesToReload = loadedPages.toList()
            if (pagesToReload.isEmpty() && info.total == 0) {
                setEmptyNow()
                return
            }
            for (page in pagesToReload) {
                val start = page * PAGE_SIZE
                if (start >= info.total && page != 0) continue
                val cached = attempt { cache.listPage(list, start, PAGE_SIZE) }
                    ?: List(PAGE_SIZE) { null }
                val present = cached.filterNotNull()
                if (present.isNotEmpty()) attempt { loadCacheItems(kind, present) }
                applyPage(page, cached, info.total, null)
            }
            if (pagesToReload.isEmpty()) {
                val page = attempt { cache.listPage(list, 0, PAGE_SIZE) }
                    ?: List(PAGE_SIZE) { null }
                val present = page.filterNotNull()
                if (present.isNotEmpty()) attempt { loadCacheItems(kind, present) }
                applyPage(0, page, info.total, null)
            }
            requestRebuild()
        }

        private fun scheduleRevalidate(page: Int) {
            val key = effectivePage(page)
            if (!revalidating.add(key)) return
            scope.launch {
                try {
                    fetchServer(if (isSinglePageList) 0 else key)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Unit
                } finally {
                    revalidating.remove(key)
                }
            }
        }

        private fun effectivePage(page: Int): Int = if (isSinglePageList) 0 else page

        private fun isPageStale(page: Int): Boolean {
            val effective = effectivePage(page)
            val timestamp = synchronized(dataLock) {
                if (effective < 0 || effective >= fetchedAt.size) 0L else fetchedAt[effective]
            }
            return System.currentTimeMillis() - timestamp > PAGE_TTL_MS
        }

        private fun applyPage(
            page: Int,
            pageIds: List<String?>,
            newTotal: Int,
            fetchedAtValue: Long?,
        ) {
            synchronized(dataLock) {
                if (!totalKnown || newTotal != total) {
                    val resized = arrayOfNulls<String>(newTotal)
                    System.arraycopy(ids, 0, resized, 0, min(ids.size, newTotal))
                    ids = resized
                    total = newTotal
                    totalKnown = true
                }
                val start = page * PAGE_SIZE
                for (index in pageIds.indices) {
                    val position = start + index
                    if (position in 0 until total) ids[position] = pageIds[index]
                }
                if (fetchedAtValue != null) {
                    val effective = effectivePage(page)
                    if (effective >= fetchedAt.size) fetchedAt = fetchedAt.copyOf(effective + 1)
                    fetchedAt[effective] = fetchedAtValue
                }
            }
            if (pageIds.any { it != null }) loadedPages += page
            pageIds.filterNotNullTo(loadedIds)
            requestRebuild()
        }

        private fun setEmptyNow() {
            synchronized(dataLock) {
                total = 0
                totalKnown = true
                ids = arrayOfNulls(0)
                fetchedAt = LongArray(0)
            }
            loadedPages.clear()
            requestRebuild()
        }

        private fun buildSnapshot(): Snapshot {
            val (idsCopy, size) = synchronized(dataLock) { ids.copyOf() to total }
            val items = AtomicReferenceArray<T?>(size)
            for (index in 0 until size) {
                val id = idsCopy.getOrNull(index) ?: continue
                @Suppress("UNCHECKED_CAST")
                val item = memoryItem(kind, id) as T?
                if (item != null) items.set(index, item)
            }
            return Snapshot(idsCopy, items)
        }

        private fun isSameAsLast(next: Snapshot): Boolean {
            val last = lastEmitted ?: return false
            if (last.size != next.size) return false
            if (!last.ids.contentEquals(next.ids)) return false
            for (index in 0 until next.size) {
                if (last.items.get(index) !== next.items.get(index)) return false
            }
            return true
        }

        private inner class Snapshot(
            val ids: Array<String?>,
            val items: AtomicReferenceArray<T?>,
        ) : LazyList<T> {
            override val size: Int get() = items.length()

            override fun get(index: Int): Entry<T> {
                if (index !in 0 until size) throw IndexOutOfBoundsException()
                return SnapshotEntry(this, index)
            }

            override fun slice(from: Int, count: Int): LazyList<T> {
                val start = from.coerceIn(0, size)
                val end = (from + count).coerceIn(start, size)
                return Slice(this, start, end - start)
            }
        }

        private inner class Slice(
            private val parent: Snapshot,
            private val offset: Int,
            override val size: Int,
        ) : LazyList<T> {
            override fun get(index: Int): Entry<T> {
                if (index !in 0 until size) throw IndexOutOfBoundsException()
                return parent.get(offset + index)
            }

            override fun slice(from: Int, count: Int): LazyList<T> {
                val start = from.coerceIn(0, size)
                val end = (from + count).coerceIn(start, size)
                return Slice(parent, offset + start, end - start)
            }
        }

        private inner class SnapshotEntry(
            private val snapshot: Snapshot,
            private val index: Int,
        ) : Entry<T> {
            override fun peek(): T? = snapshot.items.get(index)

            override fun observe(): Flow<T?> = flow {
                peek()?.let {
                    emit(it)
                    return@flow
                }
                emit(null)
                val value = awaitItem(index)
                if (value != null) snapshot.items.compareAndSet(index, null, value)
                emit(value)
            }
        }
    }

    private data class StarredKey(
        val tracks: Set<String>,
        val albums: Set<String>,
        val artists: Set<String>,
    )

    private data class PlanTrack(val id: String, val size: Long)
    private data class PlanItem(val tracks: List<PlanTrack>)
    private data class PlannedList(val list: AbstractList<*>, val items: List<PlanItem>)
    private data class PlanSnapshot(val lists: List<PlannedList>)

    private data class AndroidParts(
        val config: OfflineConfigStore,
        val foreground: ForegroundWatcher,
    )

    private enum class ItemKind {
        TRACK,
        ALBUM,
        ARTIST,
        PLAYLIST,
    }

    private companion object {
        const val PAGE_SIZE = 50
        const val PREFETCH_DISTANCE = 10
        const val BUILD_INTERVAL_MS = 100L
        const val PAGE_TTL_MS = 60_000L
        const val ITEM_TTL_MS = 60_000L
        const val STARRED_INTERVAL_MS = 30_000L
        const val PLANNER_INTERVAL_MS = 3_600_000L
        const val MEGABYTE = 1024L * 1024L
    }
}
