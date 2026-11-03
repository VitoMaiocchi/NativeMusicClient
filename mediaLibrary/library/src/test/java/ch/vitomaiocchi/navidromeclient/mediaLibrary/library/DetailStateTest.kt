/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that opening an album or playlist fetches its real detail rather than reusing rows left behind by a list screen.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailStateTest {

    private val library = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING, "")

    private fun realTracks(): List<ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack> =
        (0 until 4).map { libTrack("t$it", albumId = "al", title = "Real $it", trackNumber = it + 1) }

    private fun guessedTracks(): List<ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack> =
        (0 until 4).map { libTrack("t$it", albumId = "al", title = "Guess $it") }

    private suspend fun awaitTrue(timeoutMs: Long = 5_000, block: suspend () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!block()) delay(5)
        }
    }

    private suspend fun trackTitles(repository: MediaRepositoryImpl, albumId: String): List<String?> {
        val rows = repository.getList(TrackList.Album(albumId)).firstWhere { it.size > 0 }
        return (0 until rows.size).map { (rows[it].observe().last() as Track?)?.title }
    }

    @Test
    fun `opening an album after loading tracks persists the real tracklist, not the track rows`() =
        runBlocking {
            val local = FakeLocalLibrary()
            val remote = FakeRemoteLibrary().apply {
                albumsById["al"] = libAlbum("al", name = "Album")
                seedAlbumDetail(AlbumDetail(libAlbum("al", name = "Album"), realTracks()))
            }
            local.seedAlbums(libAlbum("al", name = "Album"))
            local.seedTracks(*guessedTracks().toTypedArray())
            val repository = MediaRepositoryImpl(remote, local, FakeMediaSources())

            assertEquals("Album", repository.getItem<Album>("al").first()?.name)

            assertTrue("the album detail must have been fetched", remote.albumDetailCalls >= 1)
            assertEquals(
                "the album screen must not rebuild the tracklist from the library's rows",
                listOf("Real 0", "Real 1", "Real 2", "Real 3"),
                local.getTracks(TrackList.Album("al"), 0, 100).map { it.title },
            )

            remote.online = false
            assertEquals(
                listOf("Real 0", "Real 1", "Real 2", "Real 3"),
                trackTitles(repository, "al"),
            )
        }

    @Test
    fun `opening a playlist a list screen cached still persists its entries`() = runBlocking {
        val local = FakeLocalLibrary()
        val entries = (0 until 3).map { libTrack("e$it") }
        val remote = FakeRemoteLibrary().apply {
            playlistsById["pl"] = libPlaylist("pl", name = "Mix", songCount = 3)
            seedPlaylistDetail(PlaylistDetail(libPlaylist("pl", name = "Mix", songCount = 3), entries))
        }
        val repository = MediaRepositoryImpl(remote, local, FakeMediaSources())

        repository.getList(PlaylistList).firstWhere { it.size == 1 }
        assertEquals("Mix", repository.getItem<Playlist>("pl").first()?.name)

        awaitTrue { local.getTracks(TrackList.Playlist("pl"), 0, 100).size == 3 }
        assertEquals(
            "the playlist detail must be written through even when its row is unchanged",
            listOf("e0", "e1", "e2"),
            local.getTracks(TrackList.Playlist("pl"), 0, 100).map { it.id },
        )
    }

    @Test
    fun `opening an artist a list screen cached still persists its albums`() = runBlocking {
        val local = FakeLocalLibrary()
        val albums = (0 until 2).map { libAlbum("a$it", artistId = "ar") }
        val remote = FakeRemoteLibrary().apply {
            artistsById["ar"] = libArtist("ar", name = "Band")
            seedArtistDetail(ArtistDetail(libArtist("ar", name = "Band"), albums))
        }
        val repository = MediaRepositoryImpl(remote, local, FakeMediaSources())

        repository.getList(AlbumList.Artist("ar")).firstWhere { it.size == 2 }
        assertEquals("Band", repository.getItem<Artist>("ar").first()?.name)

        awaitTrue { local.albumsById.keys.containsAll(listOf("a0", "a1")) }
        assertTrue(
            "the artist detail's albums must be written through",
            local.albumsById.keys.containsAll(listOf("a0", "a1")),
        )
    }

    @Test
    fun `an album whose cached rows disagree with the detail replaces them on disk`() = runBlocking {
        val local = FakeLocalLibrary()
        local.seedTracks(libTrack("x", albumId = "al", title = "Wrong", trackNumber = 9))
        val remote = FakeRemoteLibrary().apply {
            seedAlbumDetail(AlbumDetail(libAlbum("al"), listOf(libTrack("x", albumId = "al", title = "Right", trackNumber = 1))))
        }
        val repository = MediaRepositoryImpl(remote, local, FakeMediaSources())

        val rows = repository.getList(TrackList.Album("al")).firstWhere { it.size == 1 }

        assertEquals("Right", (rows[0].observe().last() as Track?)?.title)
        assertEquals("the detail replaced the stale row on disk", "Right", local.tracksById.getValue("x").title)
        assertTrue("the album detail must be fetched", remote.albumDetailCalls >= 1)
    }

    @Test
    fun `a second open of the same album still shows the detail offline`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply {
            seedAlbumDetail(AlbumDetail(libAlbum("al"), realTracks()))
        }
        local.seedTracks(*guessedTracks().toTypedArray())
        val repository = MediaRepositoryImpl(remote, local, FakeMediaSources())

        assertEquals(listOf("Real 0", "Real 1", "Real 2", "Real 3"), trackTitles(repository, "al"))
        val callsAfterFirstOpen = remote.albumDetailCalls

        remote.online = false
        assertEquals(
            listOf("Real 0", "Real 1", "Real 2", "Real 3"),
            trackTitles(repository, "al"),
        )
        assertTrue("the album detail was fetched at least once", callsAfterFirstOpen >= 1)
    }
}
