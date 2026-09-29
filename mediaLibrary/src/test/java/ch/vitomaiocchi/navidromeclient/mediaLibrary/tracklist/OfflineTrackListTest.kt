package ch.vitomaiocchi.navidromeclient.mediaLibrary.tracklist

import androidx.room.Room
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.SearchPage
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.MusicDatabase
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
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
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineTrackListTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING)

    private fun loader(backend: FakeBackend): TrackListLoader {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        return TrackListLoader(backend, db)
    }

    @Test
    fun `scrolling past the cached page stays blank instead of throwing when the server is gone`() = runBlocking {
        val backend = FakeBackend()
        val loader = loader(backend)
        val source = loader.source(list)!!

        loader.refresh(source) // online: page 0 and the total land in Room
        backend.online = false

        val rows = withTimeout(10_000) { loader.observe(loader.source(list)!!).first() }
        assertEquals(TOTAL, rows.size)

        // Row 0 is cached; a row in a page that was never fetched must resolve to
        // nothing instead of failing the read.
        assertEquals("track-0", withTimeout(10_000) { rows[0].observe().last() }?.id)
        assertNull(withTimeout(10_000) { rows[TOTAL - 1].observe().last() })
    }

    @Test
    fun `a page the server could not answer is not re-requested while it stays offline`() = runBlocking {
        val backend = FakeBackend()
        val loader = loader(backend)
        loader.refresh(loader.source(list)!!)
        val callsAfterRefresh = backend.calls
        backend.online = false

        val rows = withTimeout(10_000) { loader.observe(loader.source(list)!!).first() }

        assertNull(withTimeout(10_000) { rows[60].observe().last() })
        assertNull(withTimeout(10_000) { rows[61].observe().last() }) // same page, known unreachable
        assertEquals(callsAfterRefresh + 1, backend.calls)
    }

    @Test
    fun `a page that failed is fetched again once the server answers`() = runBlocking {
        val backend = FakeBackend()
        val loader = loader(backend)
        loader.refresh(loader.source(list)!!)

        backend.online = false
        val rows = withTimeout(10_000) { loader.observe(loader.source(list)!!).first() }
        assertNull(withTimeout(10_000) { rows[60].observe().last() })

        backend.online = true
        loader.refresh(loader.source(list)!!) // a successful refresh means connectivity is back

        assertEquals("track-60", withTimeout(10_000) { rows[60].observe().last() }?.id)
    }

    private class FakeBackend(var online: Boolean = true) : BackendAPI {

        var calls = 0

        override suspend fun songsPage(
            sortType: SortType,
            sortOrder: SortOrder,
            offset: Int,
            size: Int,
        ): Page<Track> {
            calls++
            if (!online) throw IOException("offline")
            val items = (offset until minOf(offset + size, TOTAL)).map { track(it) }
            return Page(items, TOTAL)
        }

        override suspend fun albumsPage(
            sortType: SortType,
            sortOrder: SortOrder,
            offset: Int,
            size: Int,
        ): Page<Album> = unsupported()

        override suspend fun artistsPage(
            sortType: SortType,
            sortOrder: SortOrder,
            offset: Int,
            size: Int,
        ): Page<Artist> = unsupported()

        override suspend fun starredTracks(): List<Track> = unsupported()
        override suspend fun starredAlbums(): List<Album> = unsupported()
        override suspend fun song(id: String): Track? = unsupported()
        override suspend fun album(id: String): AlbumDetail = unsupported()
        override suspend fun artist(id: String): ArtistDetail = unsupported()
        override suspend fun playlists(): List<Playlist> = unsupported()
        override suspend fun playlist(id: String): PlaylistDetail = unsupported()
        override suspend fun search(query: String, offset: Int, size: Int): SearchPage = unsupported()
        override suspend fun setRating(id: String, rating: Int) = unsupported()
        override suspend fun setStarred(id: String, starred: Boolean) = unsupported()
        override suspend fun scrobble(id: String, timestampMillis: Long) = unsupported()

        private fun unsupported(): Nothing = error("the track-list read path must not call this")
    }

    private companion object {
        const val TOTAL = 120

        fun track(position: Int) = Track(
            id = "track-$position",
            title = "Track $position",
            artist = "Artist",
            coverArt = "art-$position",
            artistId = "artist",
            albumId = "album",
            userRating = 0,
            duration = 180.seconds,
        )
    }
}
