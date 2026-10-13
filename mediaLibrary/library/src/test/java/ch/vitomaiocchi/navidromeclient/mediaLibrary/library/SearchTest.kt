package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.SearchPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search is the one read that asks the server first and the cache only when that
 * call fails. A query shorter than the minimum is empty; the server's answer is
 * capped and written to disk so the same query can still be answered offline.
 */
class SearchTest {

    private fun repo(local: FakeLocalLibrary, remote: FakeRemoteLibrary) = MediaRepositoryImpl(remote, local, FakeMediaSources())

    private suspend fun LazyList<SearchResult>.items(): List<SearchResult> =
        (0 until size).map { this[it].observe().last()!! }

    @Test
    fun `a query shorter than the minimum is empty and never reaches the wire`() = runBlocking {
        val remote = FakeRemoteLibrary()
        val results = repo(FakeLocalLibrary(), remote).search("a").first()

        assertEquals(0, results.size)
        assertEquals(0, remote.searchCalls)
    }

    @Test
    fun `a blank query is trimmed and never reaches the wire`() = runBlocking {
        val remote = FakeRemoteLibrary()
        val results = repo(FakeLocalLibrary(), remote).search("   ").first()

        assertEquals(0, results.size)
        assertEquals(0, remote.searchCalls)
    }

    @Test
    fun `the server's results are returned and written to disk`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply {
            seedTrackLists(libTrack("hit", title = "Needle"))
        }
        val results = repo(local, remote).search("needle").first().items()

        assertEquals(1, results.size)
        assertTrue(results[0] is SearchResult.TrackResult)
        assertTrue("the server's hit must reach disk", local.tracksById.containsKey("hit"))
    }

    @Test
    fun `an offline search falls back to what the cache holds`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("cached", title = "Needle")) }
        val remote = FakeRemoteLibrary().apply { online = false }

        val results = repo(local, remote).search("needle").first().items()

        assertEquals(1, results.size)
        assertTrue(results[0] is SearchResult.TrackResult)
    }

    @Test
    fun `the server's answer is capped at the maximum`() = runBlocking {
        val remote = FakeRemoteLibrary().apply {
            // Each page carries a full page of tracks, albums and artists at once,
            // which is exactly how a result list could overshoot the cap.
            searchProvider = { _, offset, size ->
                SearchPage(
                    tracks = (offset until offset + size).map { libTrack("t$it", title = "qu$it") },
                    albums = (offset until offset + size).map { libAlbum("a$it", name = "qu$it") },
                    artists = (offset until offset + size).map { libArtist("r$it", name = "qu$it") },
                )
            }
        }

        val results = repo(FakeLocalLibrary(), remote).search("qu").first()

        assertEquals("the cap is on the results, not on the offsets asked for", 500, results.size)
    }

    @Test
    fun `a server error still falls back to the cache`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("cached", title = "Needle")) }
        val remote = FakeRemoteLibrary().apply { searchProvider = { _, _, _ -> error("boom") } }

        val results = repo(local, remote).search("needle").first().items()

        assertEquals(1, results.size)
    }
}
