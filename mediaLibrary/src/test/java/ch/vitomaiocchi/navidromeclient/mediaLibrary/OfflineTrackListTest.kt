/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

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

    private suspend fun awaitUntil(block: suspend () -> Boolean) {
        withTimeout(10_000) { while (!block()) delay(10) }
    }

    @Test
    fun `scrolling past the cached page stays blank instead of throwing when the server is gone`() = runBlocking {
        val remote = FakeRemote()
        val repository = repository(remote)
        val rows = withTimeout(10_000) { repository.getList(list).first { it.size == TOTAL } }
        remote.online = false

        assertEquals("track-0", withTimeout(10_000) { rows[0].observe().last() }?.id)
        assertNull(withTimeout(10_000) { rows[TOTAL - 1].observe().last() })
    }

    @Test
    fun `a page the server could not answer is not re-requested while it stays offline`() = runBlocking {
        val remote = FakeRemote()
        val repository = repository(remote)
        val rows = withTimeout(10_000) { repository.getList(list).first { it.size == TOTAL } }
        remote.online = false

        assertNull(withTimeout(10_000) { rows[SECOND_PAGE].observe().last() })
        assertEquals(1, remote.attempts(offset = SECOND_PAGE))
        assertNull(withTimeout(10_000) { rows[SECOND_PAGE + 1].observe().last() })
        assertEquals(1, remote.attempts(offset = SECOND_PAGE))
    }

    @Test
    fun `a page that failed is fetched again once the server answers`() = runBlocking {
        val remote = FakeRemote()
        val repository = repository(remote)
        val rows = withTimeout(10_000) { repository.getList(list).first { it.size == TOTAL } }

        remote.online = false
        assertNull(withTimeout(10_000) { rows[SECOND_PAGE].observe().last() })
        assertEquals(1, remote.attempts(offset = SECOND_PAGE))

        remote.online = true
        repository.refresh(list)

        awaitUntil { withTimeout(5_000) { rows[SECOND_PAGE].observe().last() }?.id == "track-$SECOND_PAGE" }
        assertEquals(2, remote.attempts(offset = SECOND_PAGE))
    }

    private class FakeRemote(var online: Boolean = true) : RemoteLibrary {

        private val offsets = CopyOnWriteArrayList<Int>()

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
        const val TOTAL = 400
        const val SECOND_PAGE = 200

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

private object NoSources : MediaSources {
    override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> =
        flowOf(CoverArt.Missing)
    override fun audioSource(track: Track): AudioSource = AudioSource.Network("stream://${track.id}")

    override fun setOfflineCacheSize(sizes: List<Pair<AbstractList<*>, Int>>, globalMax: Int) = Unit
    override fun getOfflineCacheSize(): Flow<List<Triple<AbstractList<*>, Int, Int>>> =
        flowOf(emptyList())
    override fun currentlyDownloading(): Flow<Triple<Track?, Int, Int>> =
        flowOf(Triple(null, 0, 0))
    override fun isAvailableOffline(track: Track): Boolean = false
}
