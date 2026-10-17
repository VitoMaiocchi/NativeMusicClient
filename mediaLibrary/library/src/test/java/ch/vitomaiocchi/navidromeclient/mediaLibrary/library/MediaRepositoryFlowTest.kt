package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The repository's read paths, end to end, against an in-memory disk and a fake
 * server. The two seams are the only thing faked: the cache, the paging, the
 * lazy lists and the refresh are the real ones.
 */
class MediaRepositoryFlowTest {

    private val library = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")

    private fun repo(local: FakeLocalLibrary, remote: FakeRemoteLibrary) =
        MediaRepositoryImpl(remote, local, FakeMediaSources())

    private fun tracks(total: Int, albumId: String = "album"): List<LibTrack> =
        (0 until total).map { libTrack("t$it", albumId = albumId, playCount = (total - it).toLong()) }

    private suspend fun LazyList<*>.ids(): List<String?> =
        (0 until size).map { index -> (this[index].observe().last() as Track?)?.id }

    // --- Empty request ---

    @Test
    fun `an empty track list is empty and never reaches the seams`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary()
        val rows = repo(local, remote).getList(TrackList.Empty).first()

        assertEquals(0, rows.size)
        assertEquals(0, remote.trackPageCalls)
    }

    // --- Local first, then the server ---

    @Test
    fun `the first paint is the local rows and the server's answer replaces them`() = runBlocking {
        val local = FakeLocalLibrary().apply {
            seedPlaylists(libPlaylist("p1", name = "Local Only"))
        }
        val remote = FakeRemoteLibrary().apply {
            playlistsById["p2"] = libPlaylist("p2", name = "From Server")
            delayMillis = 150
        }

        val emissions = repo(local, remote).getList(PlaylistList).takeAll(2)

        // The disk answers first, then the server's copy replaces it wholesale.
        assertEquals(listOf("Local Only"), emissions.first().rows().map { it.name })
        assertEquals(listOf("From Server"), emissions.last().rows().map { it.name })
    }

    @Test
    fun `a cold library list first reports the local length then the server length`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("old")) }
        val remote = FakeRemoteLibrary().apply {
            seedTrackLists(*tracks(120).toTypedArray())
            delayMillis = 150
        }

        val sizes = repo(local, remote).getList(library).takeAll(2).map { it.size }

        assertEquals("the local count is the fast first paint", 1, sizes.first())
        assertEquals("the server total follows", 120, sizes.last())
    }

    // --- Online read leaves disk populated, offline re-read answers from disk ---

    @Test
    fun `an online read writes the server rows to disk and an offline read still sees them`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks(120).toTypedArray()) }

        val rows = repo(local, remote).getList(library).firstWhere { it.size == 120 }
        assertEquals(120, rows.size)
        // Pull rows in each page so the whole list is cached, not just the head.
        assertEquals("t0", rows[0].observe().last()?.id)
        assertEquals("t60", rows[60].observe().last()?.id)
        assertEquals("t119", rows[119].observe().last()?.id)

        remote.online = false
        // A fresh repository, so nothing is served from memory: only disk is left.
        val offlineRows = repo(local, remote).getList(library).firstWhere { it.size == 120 }
        assertEquals("t0", offlineRows[0].observe().last()?.id)
        assertEquals("t60", offlineRows[60].observe().last()?.id)
        assertEquals("t119", offlineRows[119].observe().last()?.id)
    }

    // --- Long detail lists, longer than one disk page ---

    @Test
    fun `a library list longer than a page resolves a row past the first page`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks(120).toTypedArray()) }

        val rows = repo(local, remote).getList(library).firstWhere { it.size == 120 }

        assertEquals("t0", rows[0].observe().last()?.id)
        assertEquals("t60", rows[60].observe().last()?.id)
        assertEquals("t119", rows[119].observe().last()?.id)
    }

    @Test
    fun `an album longer than a page resolves a row past the first page`() = runBlocking {
        val local = FakeLocalLibrary()
        val albumTracks = (0 until 120).map { libTrack("a$it", albumId = "big") }
        val remote = FakeRemoteLibrary().apply {
            seedAlbumDetail(AlbumDetail(libAlbum("big"), albumTracks))
        }

        val rows = repo(local, remote).getList(TrackList.Album("big")).firstWhere { it.size == 120 }

        assertEquals("a0", rows[0].observe().last()?.id)
        assertEquals("a60", rows[60].observe().last()?.id)
        assertEquals("a119", rows[119].observe().last()?.id)
    }

    @Test
    fun `a playlist longer than a page resolves a row past the first page`() = runBlocking {
        val local = FakeLocalLibrary()
        val entries = (0 until 120).map { libTrack("p$it") }
        val remote = FakeRemoteLibrary().apply {
            seedPlaylistDetail(PlaylistDetail(libPlaylist("pl", songCount = 120), entries))
        }

        val rows = repo(local, remote).getList(TrackList.Playlist("pl")).firstWhere { it.size == 120 }

        assertEquals("p0", rows[0].observe().last()?.id)
        assertEquals("p60", rows[60].observe().last()?.id)
        assertEquals("p119", rows[119].observe().last()?.id)
    }

    // --- Refresh ---

    @Test
    fun `refresh re-reads the head, updates disk and re-emits the new length`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks(120).toTypedArray()) }
        val repository = repo(local, remote)

        val first = repository.getList(library).firstWhere { it.size == 120 }
        assertEquals(120, first.size)

        // The server grows.
        remote.tracks.add(libTrack("extra", playCount = 999))
        val after = repository.getList(library).firstWhere { it.size == 121 }

        assertEquals(121, after.size)
        // Paging writes only what was read; the refreshed head carries the new row.
        assertTrue("the new row is on disk", local.tracksById.containsKey("extra"))
    }

    // --- Distinct sort requests do not share a cache ---

    @Test
    fun `different sort requests resolve to different orders`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply {
            seedTrackLists(
                libTrack("a", playCount = 1, createdAt = 300),
                libTrack("b", playCount = 3, createdAt = 100),
                libTrack("c", playCount = 2, createdAt = 200),
            )
        }
        val repository = repo(local, remote)

        val byPlays = repository.getList(TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, ""))
            .firstWhere { it.size == 3 }
        val byAdded = repository.getList(TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, ""))
            .firstWhere { it.size == 3 }

        assertEquals(listOf("b", "c", "a"), byPlays.ids())
        assertEquals(listOf("a", "c", "b"), byAdded.ids())
    }

    // --- Media sources ---

    @Test
    fun `covers and audio are handed straight to the sources seam`() = runBlocking {
        val sources = FakeMediaSources()
        val repository = MediaRepositoryImpl(FakeRemoteLibrary(), FakeLocalLibrary(), sources)
        val track = libTrack("track-1").toApi()

        assertEquals(CoverArt.Missing, repository.coverArt(track, 64).last())
        assertEquals(AudioSource.Network("stream://track-1"), repository.audioSource(track))
        assertEquals(listOf("art-track-1:64"), sources.covers)
        assertEquals(listOf("track-1"), sources.audios)
    }

    // --- Playlists ---

    @Test
    fun `playlists are written through when the server sends different rows`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedPlaylists(libPlaylist("p1", name = "Stale")) }
        val remote = FakeRemoteLibrary().apply {
            playlistsById["p1"] = libPlaylist("p1", name = "Fresh")
        }

        repo(local, remote).refresh(PlaylistList)

        // A refresh is fired and forgotten, so the write it makes is waited for.
        awaitUntil { local.playlistsById.getValue("p1").name == "Fresh" }
    }
}
