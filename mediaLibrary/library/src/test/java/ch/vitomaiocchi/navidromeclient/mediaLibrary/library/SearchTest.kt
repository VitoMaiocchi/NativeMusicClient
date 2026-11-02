/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that a search query is part of the cache key and flows through the same cache-first, revalidate-later path.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {

    private val tracks = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "needle")

    private fun repo(local: FakeLocalLibrary, remote: FakeRemoteLibrary) =
        MediaRepositoryImpl(remote, local, FakeMediaSources())

    private suspend fun LazyList<*>.titles(): List<String?> =
        (0 until size).map { (this[it].observe().last() as Track?)?.title }

    @Test
    fun `a query filters the rows the disk answers with`() = runBlocking {
        val local = FakeLocalLibrary().apply {
            seedTracks(
                libTrack("hit", title = "Needle in the hay", createdAt = 0),
                libTrack("other", title = "Something else", createdAt = 1),
            )
        }
        val remote = FakeRemoteLibrary().apply { online = false }

        val rows = repo(local, remote).getList(tracks).firstWhere { it.size == 1 }

        assertEquals(listOf("Needle in the hay"), rows.titles())
    }

    @Test
    fun `the query reaches the wire, which answers the same filtered list`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply {
            seedTrackLists(
                libTrack("hit", title = "Needle in the hay", createdAt = 0),
                libTrack("other", title = "Something else", createdAt = 1),
            )
        }

        val rows = repo(local, remote).getList(tracks).firstWhere { it.size == 1 }

        assertEquals(listOf("Needle in the hay"), rows.titles())
        assertTrue("the server's hit must reach disk", local.tracksById.containsKey("hit"))
        assertTrue("the server's non-match must not", !local.tracksById.containsKey("other"))
    }

    @Test
    fun `an offline query answers from what the cache holds`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("cached", title = "Needle")) }
        val remote = FakeRemoteLibrary().apply { online = false }

        val rows = repo(local, remote).getList(tracks).firstWhere { it.size == 1 }

        assertEquals(listOf("Needle"), rows.titles())
    }

    @Test
    fun `a query that matches nothing reads as empty`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("t1", title = "Nothing")) }
        val remote = FakeRemoteLibrary().apply { online = false }

        val rows = repo(local, remote).getList(tracks).first()

        assertEquals(0, rows.size)
    }

    @Test
    fun `albums and artists are queried the same way`() = runBlocking {
        val local = FakeLocalLibrary().apply {
            seedAlbums(libAlbum("a1", name = "Needle Album"), libAlbum("a2", name = "Other"))
            seedArtists(libArtist("r1", name = "Needle Band"), libArtist("r2", name = "Other"))
        }
        val remote = FakeRemoteLibrary().apply { online = false }

        val albums = repo(local, remote)
            .getList(AlbumList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "needle"))
            .firstWhere { it.size == 1 }
        val artists = repo(local, remote)
            .getList(ArtistList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "needle"))
            .firstWhere { it.size == 1 }

        assertEquals("Needle Album", albums[0].observe().last()?.name)
        assertEquals("Needle Band", artists[0].observe().last()?.name)
    }
}
