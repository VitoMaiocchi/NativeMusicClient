package ch.vitomaiocchi.navidromeclient.mediaLibrary.tracklist

import androidx.room.Room
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.database.MusicDatabase
import ch.vitomaiocchi.navidromeclient.mediaLibrary.database.RoomLocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.SearchPage
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.tracklist.TrackListLoader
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
 *
 * This drives the real library logic through the real Room cache; only the wire
 * seam is faked, which is exactly the seam a disconnected device removes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineTrackListTest {

    private val list = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING)

    private fun loader(remote: FakeRemote): TrackListLoader {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val local: LocalLibrary = RoomLocalLibrary(db)
        return TrackListLoader(remote, local)
    }

    @Test
    fun `scrolling past the cached page stays blank instead of throwing when the server is gone`() = runBlocking {
        val remote = FakeRemote()
        val loader = loader(remote)
        val source = loader.source(list)!!

        loader.refresh(source) // online: page 0 and the total land in the cache
        remote.online = false

        val rows = withTimeout(10_000) { loader.observe(loader.source(list)!!).first() }
        assertEquals(TOTAL, rows.size)

        // Row 0 is cached; a row in a page that was never fetched must resolve to
        // nothing instead of failing the read.
        assertEquals("track-0", withTimeout(10_000) { rows[0].observe().last() }?.id)
        assertNull(withTimeout(10_000) { rows[TOTAL - 1].observe().last() })
    }

    @Test
    fun `a page the server could not answer is not re-requested while it stays offline`() = runBlocking {
        val remote = FakeRemote()
        val loader = loader(remote)
        loader.refresh(loader.source(list)!!)
        val callsAfterRefresh = remote.calls
        remote.online = false

        val rows = withTimeout(10_000) { loader.observe(loader.source(list)!!).first() }

        assertNull(withTimeout(10_000) { rows[60].observe().last() })
        assertNull(withTimeout(10_000) { rows[61].observe().last() }) // same page, known unreachable
        assertEquals(callsAfterRefresh + 1, remote.calls)
    }

    @Test
    fun `a page that failed is fetched again once the server answers`() = runBlocking {
        val remote = FakeRemote()
        val loader = loader(remote)
        loader.refresh(loader.source(list)!!)

        remote.online = false
        val rows = withTimeout(10_000) { loader.observe(loader.source(list)!!).first() }
        assertNull(withTimeout(10_000) { rows[60].observe().last() })

        remote.online = true
        loader.refresh(loader.source(list)!!) // a successful refresh means connectivity is back

        assertEquals("track-60", withTimeout(10_000) { rows[60].observe().last() }?.id)
    }

    private class FakeRemote(var online: Boolean = true) : RemoteLibrary {

        var calls = 0

        override suspend fun tracksPage(
            sortType: SortType,
            sortOrder: SortOrder,
            offset: Int,
            size: Int,
        ): Page<LibTrack> {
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
        ): Page<LibAlbum> = unsupported()

        override suspend fun artistsPage(
            sortType: SortType,
            sortOrder: SortOrder,
            offset: Int,
            size: Int,
        ): Page<LibArtist> = unsupported()

        override suspend fun track(id: String): LibTrack? = unsupported()
        override suspend fun album(id: String): AlbumDetail = unsupported()
        override suspend fun artist(id: String): ArtistDetail = unsupported()
        override suspend fun playlists(): List<LibPlaylist> = unsupported()
        override suspend fun playlist(id: String): PlaylistDetail = unsupported()
        override suspend fun search(query: String, offset: Int, size: Int): SearchPage = unsupported()
        override suspend fun setRating(id: String, rating: Int) = unsupported()
        override suspend fun setStarred(id: String, starred: Boolean) = unsupported()
        override suspend fun scrobble(id: String, timestampMillis: Long) = unsupported()
        override fun coverArtUrl(coverArtId: String, size: Int): String = unsupported()
        override fun streamUrl(trackId: String): String = unsupported()

        private fun unsupported(): Nothing = error("the track-list read path must not call this")
    }

    private companion object {
        const val TOTAL = 120

        fun track(position: Int) = LibTrack(
            id = "track-$position",
            title = "Track $position",
            artist = "Artist",
            artistId = "artist",
            albumId = "album",
            coverArt = "art-$position",
            userRating = 0,
            duration = 180.seconds,
        )
    }
}
