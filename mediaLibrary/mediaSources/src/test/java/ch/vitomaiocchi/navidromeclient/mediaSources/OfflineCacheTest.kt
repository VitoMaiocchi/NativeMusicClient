/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests the persistent offline audio and cover caches, including budgets, priority accounting, progress, failure handling and restoration after a restart.
*/

package ch.vitomaiocchi.navidromeclient.mediaSources

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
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
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import java.io.File
import kotlin.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineCacheTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs: SharedPreferences =
        context.getSharedPreferences("offline_cache_test", Context.MODE_PRIVATE)
    private val audioDir = File(context.cacheDir, "offline_audio_test")
    private val coverDir = File(context.cacheDir, "offline_covers_test")
    private val scopes = mutableListOf<CoroutineScope>()

    @Before
    fun setUp() {
        clearFiles()
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        clearFiles()
        prefs.edit().clear().commit()
    }

    private fun clearFiles() {
        audioDir.deleteRecursively()
        coverDir.deleteRecursively()
    }

    private fun track(id: String, coverArt: String = "cover-$id") = Track(
        id = id,
        title = id,
        artist = "artist",
        coverArt = coverArt,
        artistId = "artist-1",
        albumId = "album-1",
        userRating = 0,
        duration = Duration.ZERO,
        offline = false,
    )

    private fun album(id: String, coverArt: String = "cover-$id") = Album(
        id = id,
        name = id,
        coverArt = coverArt,
        artist = "artist",
        artistId = "artist-1",
        userRating = 0,
    )

    private fun playlist(id: String, coverArt: String = "cover-$id") = Playlist(
        id = id,
        name = id,
        coverArt = coverArt,
        songCount = 1,
        duration = Duration.ZERO,
    )

    private fun artist(id: String, coverArt: String = "cover-$id") = Artist(
        id = id,
        name = id,
        coverArt = coverArt,
    )

    private fun source(
        library: MediaLibrary,
        fetcher: AudioFetcher,
        loader: CoverLoader = { _, _ -> null },
    ): CoilMediaSources {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scopes += scope
        return CoilMediaSources(
            context = context,
            coverArtUrl = { id, size -> "cover://$id/$size" },
            streamUrl = { id -> "audio://$id" },
            loader = loader,
            scope = scope,
            library = { library },
            fetcher = fetcher,
            prefs = prefs,
            audioDir = audioDir,
            coverDir = coverDir,
        )
    }

    private suspend fun awaitTrue(timeoutMs: Long = 10_000, block: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!block()) delay(10)
        }
    }

    private fun permanentCovers(): Int =
        coverDir.listFiles()?.count { it.name.endsWith(".cover") } ?: 0

    private suspend fun awaitCovers(count: Int) {
        awaitTrue { permanentCovers() == count && coverDir.listFiles()?.none { it.name.endsWith(".part") } != false }
    }

    private suspend fun awaitCache(
        source: CoilMediaSources,
        predicate: (List<Triple<AbstractList<*>, Int, Int>>) -> Boolean,
    ): List<Triple<AbstractList<*>, Int, Int>> =
        withTimeout(10_000) { source.getOfflineCacheSize().first(predicate) }

    @Test
    fun `downloads only what fits in the global budget`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val tracks = listOf(track("t1"), track("t2"), track("t3"))
        val fetcher = FakeFetcher(mapOf("t1" to 600_000L, "t2" to 600_000L, "t3" to 600_000L))
        val source = source(FakeLibrary(tracks = mapOf("library" to tracks)), fetcher)

        source.setOfflineCacheSize(listOf(list to 3), globalMax = 1)
        val report = awaitCache(source) { it.singleOrNull()?.second == 1 }

        assertEquals(listOf(Triple(list, 1, 1)), report)
        assertTrue(source.isAvailableOffline(tracks[0]))
        assertFalse(source.isAvailableOffline(tracks[1]))
        assertFalse(source.isAvailableOffline(tracks[2]))
        assertTrue(source.audioSource(tracks[0]) is AudioSource.File)
        assertTrue(source.audioSource(tracks[1]) is AudioSource.Network)
        assertEquals(listOf("t1"), fetcher.requests.take(1))
        val idle = withTimeout(10_000) {
            source.currentlyDownloading().first { it.first == null }
        }
        assertEquals(Triple(null, 0, 0), idle)
    }

    @Test
    fun `a partially cached list is filled up to its configured limit while online`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val two = track("t2")
        val three = track("t3")
        val fetcher = FakeFetcher(mapOf("t1" to 10_000L, "t2" to 10_000L, "t3" to 10_000L))
        val library = FakeLibrary(
            tracks = mapOf("library" to listOf(one, two, three)),
            localTracks = mapOf("library" to listOf(one)),
        )
        val source = source(library, fetcher)

        source.setOfflineCacheSize(listOf(list to 3), globalMax = 10)
        val report = awaitCache(source) { it.singleOrNull()?.second == 3 }

        assertEquals(listOf(Triple(list, 3, 1)), report)
        assertTrue(listOf(one, two, three).all(source::isAvailableOffline))
    }

    @Test
    fun `an oversized track does not block later tracks that fit`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val two = track("t2")
        val fetcher = FakeFetcher(mapOf("t1" to 2_000_000L, "t2" to 100_000L))
        val source = source(FakeLibrary(tracks = mapOf("library" to listOf(one, two))), fetcher)

        source.setOfflineCacheSize(listOf(list to 2), globalMax = 1)
        val report = awaitCache(source) { it.singleOrNull()?.second == 1 }

        assertEquals(listOf(Triple(list, 1, 1)), report)
        assertFalse(source.isAvailableOffline(one))
        assertTrue(source.isAvailableOffline(two))
        assertEquals(listOf("t1", "t2"), fetcher.requests)
    }

    @Test
    fun `earlier priorities fill first and duplicates do not count space twice`() = runBlocking {
        val first = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val second = AlbumList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val two = track("t2")
        val three = track("t3")
        val fetcher = FakeFetcher(mapOf("t1" to 600_000L, "t2" to 600_000L, "t3" to 600_000L))
        val library = FakeLibrary(
            tracks = mapOf("library" to listOf(one, two), "album:album-1" to listOf(one, three)),
            albums = listOf(album("album-1")),
        )
        val source = source(library, fetcher)

        source.setOfflineCacheSize(listOf(first to 2, second to 1), globalMax = 10)
        val report = awaitCache(source) {
            it.size == 2 && it[0].second == 2 && it[1].second == 1 && it[1].third == 1
        }

        assertEquals(listOf(Triple(first, 2, 2), Triple(second, 1, 1)), report)
        assertEquals(1, fetcher.requests.count { it == "t1" })
        assertTrue(source.isAvailableOffline(one))
        assertTrue(source.isAvailableOffline(two))
        assertTrue(source.isAvailableOffline(three))
    }

    @Test
    fun `a list limit only takes that many items from the list`() = runBlocking {
        val list = TrackList.Library(SortType.STARRED_DATE, SortOrder.ASCENDING, "")
        val one = track("t1")
        val two = track("t2")
        val fetcher = FakeFetcher(mapOf("t1" to 10_000L, "t2" to 10_000L))
        val source = source(FakeLibrary(tracks = mapOf("library" to listOf(one, two))), fetcher)

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        val report = awaitCache(source) { it.singleOrNull()?.second == 1 }

        assertEquals(listOf(Triple(list, 1, 1)), report)
        assertTrue(source.isAvailableOffline(one))
        assertFalse(source.isAvailableOffline(two))
        assertEquals(listOf("t1"), fetcher.requests)
    }

    @Test
    fun `partial downloads are discarded and never marked offline`() = runBlocking {
        val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val fetcher = FakeFetcher(mapOf("t1" to 10_000L), partialFailures = setOf("t1"))
        val source = source(FakeLibrary(tracks = mapOf("library" to listOf(one))), fetcher)

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitTrue { fetcher.finished.contains("t1") }
        awaitTrue { audioDir.listFiles().isNullOrEmpty() }

        assertFalse(source.isAvailableOffline(one))
        assertTrue(source.audioSource(one) is AudioSource.Network)
    }

    @Test
    fun `clearing the configuration removes downloaded files`() = runBlocking {
        val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val fetcher = FakeFetcher(mapOf("t1" to 10_000L))
        val source = source(FakeLibrary(tracks = mapOf("library" to listOf(one))), fetcher)

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 1 }
        assertTrue(source.isAvailableOffline(one))

        source.setOfflineCacheSize(emptyList(), globalMax = 0)
        awaitTrue { !source.isAvailableOffline(one) }

        assertTrue(source.getOfflineCacheSize().first().isEmpty())
        assertTrue(source.audioSource(one) is AudioSource.Network)
        assertTrue(audioDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun `downloaded audio and configuration survive a restart`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val library = FakeLibrary(tracks = mapOf("library" to listOf(one)))
        val firstFetcher = FakeFetcher(mapOf("t1" to 10_000L))
        val first = source(library, firstFetcher)

        first.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(first) { it.singleOrNull()?.second == 1 }
        val file = audioDir.listFiles()!!.single()

        val secondFetcher = FakeFetcher(emptyMap())
        val second = source(library, secondFetcher)
        assertTrue(second.isAvailableOffline(one))
        assertEquals(AudioSource.File(file.absolutePath), second.audioSource(one))
        assertEquals(listOf(Triple(list, 0, 0)), second.getOfflineCacheSize().first())

        second.start()
        val report = awaitCache(second) { it.singleOrNull()?.second == 1 }

        assertEquals(listOf(Triple(list, 1, 1)), report)
        assertTrue(secondFetcher.requests.isEmpty())
    }

    @Test
    fun `download progress reports the current track and totals`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val two = track("t2")
        val gate = CompletableDeferred<Unit>()
        val fetcher = FakeFetcher(
            sizes = mapOf("t1" to 10_000L, "t2" to 10_000L),
            gate = gate,
            gatedTrack = "t1",
        )
        val source = source(
            FakeLibrary(tracks = mapOf("library" to listOf(one, two))),
            fetcher,
        )

        source.setOfflineCacheSize(listOf(list to 2), globalMax = 10)
        val progress = withTimeout(10_000) {
            source.currentlyDownloading().first { it.first != null }
        }

        assertEquals("t1", progress.first?.id)
        assertEquals(0, progress.second)
        assertEquals(2, progress.third)

        gate.complete(Unit)
        awaitCache(source) { it.singleOrNull()?.second == 2 }
        val idle = withTimeout(10_000) {
            source.currentlyDownloading().first { it.first == null }
        }
        assertEquals(Triple(null, 0, 0), idle)
    }

    @Test
    fun `cover art for an offline track is kept permanently`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1", coverArt = "track-cover")
        var online: Bitmap? = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        var loads = 0
        val loader: CoverLoader = { _, _ -> loads++; online }
        val source = source(
            FakeLibrary(tracks = mapOf("library" to listOf(one))),
            FakeFetcher(mapOf("t1" to 10_000L)),
            loader,
        )

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 1 }
        awaitCovers(1)

        val loadedBefore = loads
        online = null
        val art = source.coverArt(one, 64).toList().last()

        assertTrue(art is CoverArt.Ready)
        assertEquals(loadedBefore, loads)
    }

    @Test
    fun `cover art for an offline album is kept permanently`() = runBlocking {
        val list = AlbumList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "")
        val record = album("album-1", coverArt = "album-cover")
        val one = track("t1", coverArt = "track-cover")
        var online: Bitmap? = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        var loads = 0
        val loader: CoverLoader = { _, _ -> loads++; online }
        val library = FakeLibrary(
            tracks = mapOf("album:album-1" to listOf(one)),
            albums = listOf(record),
        )
        val source = source(library, FakeFetcher(mapOf("t1" to 10_000L)), loader)

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 1 }
        awaitCovers(2)

        val loadedBefore = loads
        online = null
        val art = source.coverArt(record, 64).toList().last()

        assertTrue(art is CoverArt.Ready)
        assertEquals(loadedBefore, loads)
    }

    @Test
    fun `cover art for an offline artist includes album covers`() = runBlocking {
        val list = ArtistList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "")
        val performer = artist("artist-1", coverArt = "artist-cover")
        val record = album("album-1", coverArt = "album-cover")
        val one = track("t1", coverArt = "track-cover")
        val loader: CoverLoader = { _, _ -> Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888) }
        val library = FakeLibrary(
            tracks = mapOf("album:album-1" to listOf(one)),
            albums = listOf(record),
            artists = listOf(performer),
        )
        val source = source(library, FakeFetcher(mapOf("t1" to 10_000L)), loader)

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 1 }
        awaitCovers(3)

        assertTrue(source.coverArt(performer, 64).toList().last() is CoverArt.Ready)
    }

    @Test
    fun `cover art for an offline playlist is kept permanently`() = runBlocking {
        val list = PlaylistList
        val record = playlist("playlist-1", coverArt = "playlist-cover")
        val one = track("t1", coverArt = "track-cover")
        val loader: CoverLoader = { _, _ -> Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888) }
        val library = FakeLibrary(
            tracks = mapOf("playlist:playlist-1" to listOf(one)),
            playlists = listOf(record),
        )
        val source = source(library, FakeFetcher(mapOf("t1" to 10_000L)), loader)

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 1 }
        awaitCovers(2)

        assertTrue(source.coverArt(record, 64).toList().last() is CoverArt.Ready)
    }

    @Test
    fun `an offline reconcile keeps audio its lists no longer show`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val two = track("t2")
        val library = FakeLibrary(tracks = mapOf("library" to listOf(one, two)))
        val source = source(library, FakeFetcher(mapOf("t1" to 10_000L, "t2" to 10_000L)))

        source.setOfflineCacheSize(listOf(list to 2), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 2 }
        assertEquals(2, audioDir.listFiles()?.count { it.name.endsWith(".audio") })

        library.online = false
        library.tracks = mapOf("library" to listOf(one))
        source.setOfflineCacheSize(listOf(list to 2), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.let { report -> report.second == 1 && report.third == 1 } == true }

        assertEquals(
            "audio the local lists cannot see must survive while offline",
            2,
            audioDir.listFiles()?.count { it.name.endsWith(".audio") },
        )
    }

    @Test
    fun `a list that briefly reads empty does not delete its audio`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val two = track("t2")
        val library = FakeLibrary(tracks = mapOf("library" to listOf(one, two)))
        val source = source(library, FakeFetcher(mapOf("t1" to 10_000L, "t2" to 10_000L)))

        source.setOfflineCacheSize(listOf(list to 2), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 2 }

        library.tracks = emptyMap()
        source.setOfflineCacheSize(listOf(list to 2), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 0 }

        assertEquals(2, audioDir.listFiles()?.count { it.name.endsWith(".audio") })
        assertTrue(source.isAvailableOffline(one))
        assertTrue(source.isAvailableOffline(two))
    }

    @Test
    fun `a list limited to zero frees its audio`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1")
        val source = source(FakeLibrary(tracks = mapOf("library" to listOf(one))), FakeFetcher(mapOf("t1" to 10_000L)))

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 1 }
        assertTrue(source.isAvailableOffline(one))

        source.setOfflineCacheSize(listOf(list to 0), globalMax = 10)
        awaitTrue { !source.isAvailableOffline(one) }
        assertTrue(audioDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun `a display-sized cover never becomes the permanent cover`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1", coverArt = "track-cover")
        val source = source(
            FakeLibrary(tracks = mapOf("library" to listOf(one))),
            FakeFetcher(mapOf("t1" to 10_000L)),
            { _, size -> Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888) },
        )

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 1 }
        awaitCovers(1)
        coverDir.listFiles()?.forEach { it.delete() }

        val art = source.coverArt(one, 64).toList().last()

        assertTrue(art is CoverArt.Ready)
        assertEquals("a thumbnail must not be stored as the permanent cover", 0, coverDir.listFiles()?.size)
    }

    @Test
    fun `a permanent cover is decoded at the requested size`() = runBlocking {
        val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")
        val one = track("t1", coverArt = "track-cover")
        val source = source(
            FakeLibrary(tracks = mapOf("library" to listOf(one))),
            FakeFetcher(mapOf("t1" to 10_000L)),
            { _, _ -> Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888) },
        )

        source.setOfflineCacheSize(listOf(list to 1), globalMax = 10)
        awaitCache(source) { it.singleOrNull()?.second == 1 }
        awaitCovers(1)

        val art = source.coverArt(one, 64).toList().last() as CoverArt.Ready

        assertEquals(64, art.bitmap.width)
    }

    private class FakeFetcher(
        private val sizes: Map<String, Long>,
        private val partialFailures: Set<String> = emptySet(),
        private val gate: CompletableDeferred<Unit>? = null,
        private val gatedTrack: String? = null,
    ) : AudioFetcher {
        val requests = mutableListOf<String>()
        val finished = mutableListOf<String>()

        override suspend fun fetch(url: String, target: File, maxBytes: Long): FetchResult {
            val id = url.removePrefix("audio://")
            requests += id
            if (id == gatedTrack) gate?.await()
            val size = sizes[id] ?: run {
                finished += id
                return FetchResult.Failed
            }
            if (size > maxBytes) {
                finished += id
                return FetchResult.TooLarge
            }
            if (id in partialFailures) {
                target.writeBytes(ByteArray(32) { 1 })
                finished += id
                return FetchResult.Failed
            }
            target.writeBytes(ByteArray(size.toInt()) { (it % 251).toByte() })
            finished += id
            return FetchResult.Success(size)
        }
    }

    private class FakeLibrary(
        @Volatile var tracks: Map<String, List<Track>> = emptyMap(),
        private val albums: List<Album> = emptyList(),
        private val artists: List<Artist> = emptyList(),
        private val playlists: List<Playlist> = emptyList(),
        private val localTracks: Map<String, List<Track>> = emptyMap(),
        @Volatile var online: Boolean = true,
    ) : MediaLibrary {

        @Suppress("UNCHECKED_CAST")
        override fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>> {
            val items: List<MediaItem> = when (list) {
                TrackList.Empty -> emptyList()
                is TrackList.Library -> tracks["library"].orEmpty()
                is TrackList.Album -> tracks["album:${list.albumId}"].orEmpty()
                is TrackList.Playlist -> tracks["playlist:${list.playlistId}"].orEmpty()
                is AlbumList.Library -> albums
                is AlbumList.Artist -> albums.filter { it.artistId == list.artistId }
                is ArtistList.Library -> artists
                PlaylistList -> playlists
            }
            val stored = if (list is TrackList.Library) localTracks["library"] else null
            if (stored == null || stored.size >= items.size) return flowOf(lazy(items) as LazyList<T>)
            return flow {
                emit(lazy(stored) as LazyList<T>)
                delay(50)
                emit(lazy(items) as LazyList<T>)
            }
        }

        override fun <T : MediaItem> getItem(id: String): Flow<T?> = flowOf(null)

        override fun <T : MediaItem> refresh(list: AbstractList<T>) = Unit

        override suspend fun scrobble(track: Track, timestamp: Duration) = Unit

        override suspend fun setRating(item: MediaItem, rating: Int) = Unit

        override suspend fun setStarred(item: MediaItem, starred: Boolean) = Unit

        override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> =
            flowOf(CoverArt.Missing)

        override fun audioSource(track: Track): AudioSource =
            AudioSource.Network("audio://${track.id}")

        override fun offline(): Flow<Boolean> = flowOf(!online)

        override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) = Unit

        override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
            flowOf(emptyList())

        override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
            flowOf(Triple(null, 0, 0))

        private fun <T> lazy(items: List<T>): LazyList<T> = object : LazyList<T> {
            override val size: Int get() = items.size

            override fun get(index: Int): Entry<T> = object : Entry<T> {
                override fun peek(): T? = items.getOrNull(index)
                override fun observe(): Flow<T?> = flowOf(items.getOrNull(index))
            }

            override fun slice(from: Int, count: Int): LazyList<T> {
                val start = from.coerceIn(0, items.size)
                val end = (from + count).coerceIn(start, items.size)
                return lazy(items.subList(start, end))
            }
        }
    }
}
