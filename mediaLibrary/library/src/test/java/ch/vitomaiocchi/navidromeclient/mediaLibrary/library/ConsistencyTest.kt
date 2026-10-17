package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Disk and server disagree, and the server wins: a row the cache holds stale is
 * corrected before it is handed back, and a detail that shrank or grew is
 * reflected once it has been re-read.
 */
class ConsistencyTest {

    private val library = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "")

    private fun repo(local: FakeLocalLibrary, remote: FakeRemoteLibrary) = MediaRepositoryImpl(remote, local, FakeMediaSources())

    private fun tracks(ids: List<String>) = ids.map { libTrack(it, createdAt = ids.indexOf(it).toLong()) }

    @Test
    fun `a row read from a stale page is corrected by the server's copy`() = runBlocking {
        val local = FakeLocalLibrary().apply {
            seedTracks(libTrack("t1", title = "Stale", createdAt = 0))
        }
        val remote = FakeRemoteLibrary().apply {
            seedTrackLists(libTrack("t1", title = "Fresh", createdAt = 0))
        }

        val rows = repo(local, remote).getList(library).firstWhere { it.size == 1 }
        val title = (rows[0].observe().last() as Track?)?.title

        assertEquals("the wire-confirmed row must win", "Fresh", title)
        assertEquals("the correction must reach disk", "Fresh", local.tracksById.getValue("t1").title)
    }

    @Test
    fun `a wire-confirmed page is not overwritten by a stale disk answer`() = runBlocking {
        val local = FakeLocalLibrary().apply {
            seedTracks(libTrack("t1", title = "Stale", createdAt = 0))
        }
        val remote = FakeRemoteLibrary().apply {
            seedTrackLists(libTrack("t1", title = "Fresh", createdAt = 0))
        }
        val repository = repo(local, remote)

        repository.getList(library).firstWhere { it.size == 1 }
        awaitUntil { local.tracksById.getValue("t1").title == "Fresh" }

        // A second read must come from the confirmed page, not from disk again.
        val rows = repository.getList(library).firstWhere { it.size == 1 }
        assertEquals("Fresh", (rows[0].observe().last() as Track?)?.title)
    }

    @Test
    fun `a library shorter on the server than on disk reports the server's rows`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(*tracks((0 until 20).map { "d$it" }).toTypedArray()) }
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks((0 until 3).map { "d$it" }).toTypedArray()) }

        val rows = repo(local, remote).getList(library).firstWhere { it.size == 3 }

        assertEquals(listOf("d0", "d1", "d2"), (0 until rows.size).map { (rows[it].observe().last() as Track?)?.id })
    }

    // --- A detail that moved ---

    /**
     * The titles the album reads as, waiting for it to have [rows] rows when one is
     * named. A refresh is fired and forgotten, so the read is waited for rather
     * than assumed: the flow re-emits when the refresh rewrites the cache.
     */
    private suspend fun albumTitles(
        repository: MediaRepositoryImpl,
        albumId: String,
        rows: Int? = null,
    ): List<String?> {
        val list = repository.getList(TrackList.Album(albumId))
            .firstWhere { rows?.let { expected -> it.size == expected } ?: (it.size > 0) }
        return (0 until list.size).map { (list[it].observe().last() as Track?)?.title }
    }

    @Test
    fun `an album tracklist that grew is reflected after a refresh`() = runBlocking {
        val local = FakeLocalLibrary()
        val small = (0 until 2).map { libTrack("t$it", albumId = "al", title = "T$it", trackNumber = it + 1) }
        val grown = small + libTrack("t2", albumId = "al", title = "T2", trackNumber = 3)
        val remote = FakeRemoteLibrary().apply { seedAlbumDetail(AlbumDetail(libAlbum("al"), small.toMutableList())) }
        val repository = repo(local, remote)

        assertEquals(listOf("T0", "T1"), albumTitles(repository, "al"))

        remote.albumDetails["al"] = AlbumDetail(libAlbum("al"), grown)
        repository.refresh(TrackList.Album("al"))

        assertEquals(listOf("T0", "T1", "T2"), albumTitles(repository, "al", rows = 3))
    }

    @Test
    fun `an album tracklist that shrank is reflected after a refresh`() = runBlocking {
        val local = FakeLocalLibrary()
        val grown = (0 until 4).map { libTrack("t$it", albumId = "al", title = "T$it", trackNumber = it + 1) }
        val shrunk = grown.subList(0, 2)
        val remote = FakeRemoteLibrary().apply {
            seedAlbumDetail(AlbumDetail(libAlbum("al"), grown.toMutableList()))
        }
        val repository = repo(local, remote)

        assertEquals(listOf("T0", "T1", "T2", "T3"), albumTitles(repository, "al"))

        remote.albumDetails["al"] = AlbumDetail(libAlbum("al"), shrunk)
        repository.refresh(TrackList.Album("al"))

        assertEquals(listOf("T0", "T1"), albumTitles(repository, "al", rows = 2))
    }

    @Test
    fun `a library that grew past the first page re-emits after a refresh`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply {
            seedTrackLists(*tracks((0 until 60).map { "t$it" }).toTypedArray())
        }
        val repository = repo(local, remote)

        assertEquals(60, repository.getList(library).firstWhere { it.size == 60 }.size)

        remote.tracks.add(libTrack("late", createdAt = 100))
        repository.refresh(library)

        val rows = repository.getList(library).firstWhere { it.size == 61 }
        assertTrue(rows.size == 61)
    }
}
