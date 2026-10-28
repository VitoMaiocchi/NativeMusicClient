package ch.vitomaiocchi.navidromeclient.mediaLibrary

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.database.MusicCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.database.SqliteLocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.MediaSources
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.MediaRepositoryImpl
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Tracks screen pages lazily: it renders the full server length, and each row
 * pulls the page it sits in only when it is composed. Offline, that pull must
 * degrade to "this row is not cached" rather than throwing at the collector - the
 * row's `observe()` is collected from a composable, so an `IOException` there takes
 * the whole screen down.
 *
 * This drives the real library through the real cache; only the wire seam is
 * faked, which is exactly the seam a disconnected device removes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineTrackListTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")

    private fun repository(remote: FakeRemote): MediaRepositoryImpl =
        MediaRepositoryImpl(
            remote,
            SqliteLocalLibrary(MusicCache.inMemory(RuntimeEnvironment.getApplication())),
            NoSources,
        )

    /** Polls [block] until it holds, so a background refresh can be observed. */
    private suspend fun awaitUntil(block: suspend () -> Boolean) {
        withTimeout(10_000) { while (!block()) delay(10) }
    }

    @Test
    fun `scrolling past the cached page stays blank instead of throwing when the server is gone`() = runBlocking {
        val remote = FakeRemote()
        val repository = repository(remote)
        // Online: the total and the head page land in the cache.
        val rows = withTimeout(10_000) { repository.getList(list).first { it.size == TOTAL } }
        remote.online = false

        // Row 0 is cached; a row in a page that was never fetched must resolve to
        // nothing instead of failing the read.
        assertEquals("track-0", withTimeout(10_000) { rows[0].observe().last() }?.id)
        assertNull(withTimeout(10_000) { rows[TOTAL - 1].observe().last() })
    }

    @Test
    fun `a page the server could not answer is not re-requested while it stays offline`() = runBlocking {
        val remote = FakeRemote()
        val repository = repository(remote)
        val rows = withTimeout(10_000) { repository.getList(list).first { it.size == TOTAL } }
        remote.online = false

        assertNull(withTimeout(10_000) { rows[60].observe().last() })
        assertEquals(1, remote.attempts(offset = 50))
        // Same page: it is already known unreachable, so it is not asked again.
        assertNull(withTimeout(10_000) { rows[61].observe().last() })
        assertEquals(1, remote.attempts(offset = 50))
    }

    @Test
    fun `a page that failed is fetched again once the server answers`() = runBlocking {
        val remote = FakeRemote()
        val repository = repository(remote)
        val rows = withTimeout(10_000) { repository.getList(list).first { it.size == TOTAL } }

        remote.online = false
        assertNull(withTimeout(10_000) { rows[60].observe().last() })
        assertEquals(1, remote.attempts(offset = 50))

        remote.online = true
        repository.refresh(list) // a successful refresh means connectivity is back

        awaitUntil { withTimeout(5_000) { rows[60].observe().last() }?.id == "track-60" }
        assertEquals(2, remote.attempts(offset = 50))
    }

    private class FakeRemote(var online: Boolean = true) : RemoteLibrary {

        private val offsets = CopyOnWriteArrayList<Int>()

        /** How many times this offset was asked for. */
        fun attempts(offset: Int): Int = offsets.count { it == offset }

        override suspend fun tracksPage(
            sortType: SortType,
            sortOrder: SortOrder,
            query: String,
            offset: Int,
            size: Int,
        ): Page<LibTrack> {
            offsets += offset
            if (!online) throw IOException("offline")
            val items = (offset until minOf(offset + size, TOTAL)).map(::track)
            return Page(items, TOTAL)
        }

        override suspend fun albumsPage(
            sortType: SortType,
            sortOrder: SortOrder,
            query: String,
            offset: Int,
            size: Int,
        ): Page<LibAlbum> = unsupported()

        override suspend fun artistsPage(
            sortType: SortType,
            sortOrder: SortOrder,
            query: String,
            offset: Int,
            size: Int,
        ): Page<LibArtist> = unsupported()

        override suspend fun track(id: String): LibTrack? = unsupported()
        override suspend fun album(id: String): AlbumDetail = unsupported()
        override suspend fun artist(id: String): ArtistDetail = unsupported()
        override suspend fun playlists(): List<LibPlaylist> = unsupported()
        override suspend fun playlist(id: String): PlaylistDetail = unsupported()
        override suspend fun setRating(id: String, rating: Int) = unsupported()
        override suspend fun setStarred(id: String, starred: Boolean) = unsupported()
        override suspend fun scrobble(id: String, timestampMillis: Long) = unsupported()
        override suspend fun ping() {
            if (!online) throw IOException("offline")
        }
        override fun coverArtUrl(coverArtId: String, size: Int): String = unsupported()
        override fun streamUrl(trackId: String): String = unsupported()

        private fun unsupported(): Nothing = error("the track-list read path must not call this")
    }

    private companion object {
        const val TOTAL = 120

        // Play count descends with position, so the server order *is* the position
        // order and a row's index is the track's number.
        fun track(position: Int) = LibTrack(
            id = "track-$position",
            title = "Track $position",
            artist = "Artist",
            artistId = "artist",
            albumId = "album",
            coverArt = "art-$position",
            userRating = 0,
            duration = 180.seconds,
            playCount = (TOTAL - position).toLong(),
        )
    }
}

/** The source seam, stubbed: this test is about the read paths, not covers or audio. */
private object NoSources : MediaSources {
    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> =
        flowOf(CoverArt.Missing)
    override fun audioSource(track: Track): AudioSource = AudioSource.Network("stream://${track.id}")

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) = Unit
    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        flowOf(emptyList())
    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        flowOf(Triple(null, 0, 0))
}
