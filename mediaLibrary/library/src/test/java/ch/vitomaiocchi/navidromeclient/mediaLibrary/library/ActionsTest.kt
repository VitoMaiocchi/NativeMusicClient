/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests the write actions against fake seams: optimistic local writes, rollback on refusal and fire-and-forget scrobbling.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionsTest {

    private fun repo(local: FakeLocalLibrary, remote: FakeRemoteLibrary) = MediaRepositoryImpl(remote, local, FakeMediaSources())

    @Test
    fun `a rating is written to disk at once and sent to the server`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("t1", userRating = 1)) }
        val remote = FakeRemoteLibrary()

        repo(local, remote).setRating(libTrack("t1").toApi(), 5)

        assertEquals("the local row moves at once", 5, local.tracksById.getValue("t1").userRating)
        assertEquals(listOf("t1" to 5), remote.ratingCalls)
    }

    @Test
    fun `a refused rating is rolled back and the failure is rethrown`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("t1", userRating = 1)) }
        val remote = FakeRemoteLibrary().apply { writeFails = true }

        val failure = runCatching { repo(local, remote).setRating(libTrack("t1").toApi(), 5) }.exceptionOrNull()

        assertTrue("the failure must reach the caller", failure is IOException)
        assertEquals("the optimistic write must be undone", 1, local.tracksById.getValue("t1").userRating)
    }

    @Test
    fun `rating a track the cache does not hold still reaches the server`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary()

        repo(local, remote).setRating(libTrack("missing").toApi(), 3)

        assertEquals(listOf("missing" to 3), remote.ratingCalls)
        assertEquals(0, local.tracksById.size)
    }

    @Test
    fun `rating an album mirrors the value on the album row`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedAlbums(libAlbum("a1", userRating = 2)) }
        val remote = FakeRemoteLibrary()

        repo(local, remote).setRating(libAlbum("a1").toApi(), 4)

        assertEquals(4, local.albumsById.getValue("a1").userRating)
        assertEquals(listOf("a1" to 4), remote.ratingCalls)
    }

    @Test
    fun `a refused album rating is rolled back`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedAlbums(libAlbum("a1", userRating = 2)) }
        val remote = FakeRemoteLibrary().apply { writeFails = true }

        runCatching { repo(local, remote).setRating(libAlbum("a1").toApi(), 4) }

        assertEquals(2, local.albumsById.getValue("a1").userRating)
    }

    @Test
    fun `rating an artist mirrors the value on the artist row`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedArtists(libArtist("r1", userRating = 1)) }
        val remote = FakeRemoteLibrary()

        repo(local, remote).setRating(libArtist("r1").toApi(), 5)

        assertEquals(5, local.artistsById.getValue("r1").userRating)
        assertEquals(listOf("r1" to 5), remote.ratingCalls)
    }

    @Test
    fun `starring a track records when it was starred`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("t1")) }
        val remote = FakeRemoteLibrary()

        repo(local, remote).setStarred(libTrack("t1").toApi(), true)

        val starredAt = local.tracksById.getValue("t1").starredAt
        assertNotNull("a starred track needs a starred date", starredAt)
        assertEquals(listOf("t1" to true), remote.starredCalls)
    }

    @Test
    fun `unstarring a track clears the starred date`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("t1", starredAt = 123)) }
        val remote = FakeRemoteLibrary()

        repo(local, remote).setStarred(libTrack("t1").toApi(), false)

        assertNull(local.tracksById.getValue("t1").starredAt)
    }

    @Test
    fun `starring an album mirrors the flag on the album row`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedAlbums(libAlbum("al")) }
        val remote = FakeRemoteLibrary()

        repo(local, remote).setStarred(libAlbum("al").toApi(), true)

        assertNotNull("an album row must be mirror the star", local.albumsById.getValue("al").starredAt)
        assertEquals(listOf("al" to true), remote.starredCalls)
    }

    @Test
    fun `starring an artist mirrors the flag on the artist row`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedArtists(libArtist("ar")) }
        val remote = FakeRemoteLibrary()

        repo(local, remote).setStarred(libArtist("ar").toApi(), true)

        assertNotNull("an artist row must mirror the star", local.artistsById.getValue("ar").starredAt)
    }

    @Test
    fun `starring an id the cache does not hold still reaches the server`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary()

        repo(local, remote).setStarred(libArtist("unknown").toApi(), true)

        assertEquals(listOf("unknown" to true), remote.starredCalls)
    }

    @Test
    fun `a scrobble is sent with its timestamp in milliseconds`() = runBlocking {
        val remote = FakeRemoteLibrary()

        repo(FakeLocalLibrary(), remote).scrobble(libTrack("t1").toApi(), 42.seconds)

        assertEquals(listOf("t1" to 42_000L), remote.scrobbles)
    }

    @Test
    fun `a failed scrobble is surfaced to the caller`() = runBlocking {
        val remote = FakeRemoteLibrary().apply { online = false }

        val failure = runCatching { repo(FakeLocalLibrary(), remote).scrobble(libTrack("t1").toApi(), 1.seconds) }.exceptionOrNull()

        assertTrue(failure is IOException)
    }
}
