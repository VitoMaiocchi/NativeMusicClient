/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests the single-row and whole-list reads: local answers, remote write-through and refresh behavior while offline.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositoryReadsTest {

    private fun repo(local: FakeLocalLibrary, remote: FakeRemoteLibrary) = MediaRepositoryImpl(remote, local, FakeMediaSources())

    @Test
    fun `a track read offline answers from the disk`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("t1", title = "On disk")) }
        val remote = FakeRemoteLibrary().apply { online = false }

        assertEquals("On disk", repo(local, remote).getItem<Track>("t1").first()?.title)
    }

    @Test
    fun `a track read online writes the server's copy through`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(libTrack("t1", title = "Stale")) }
        val remote = FakeRemoteLibrary().apply { seedTrackLists(libTrack("t1", title = "Fresh")) }

        val row = repo(local, remote).getItem<Track>("t1").firstWhere { it?.title == "Fresh" }

        assertEquals("Fresh", row?.title)
        assertEquals("the server's row must reach disk", "Fresh", local.tracksById.getValue("t1").title)
    }

    @Test
    fun `a track the disk does not hold is null offline without crashing`() = runBlocking {
        val remote = FakeRemoteLibrary().apply { online = false }

        assertNull(repo(FakeLocalLibrary(), remote).getItem<Track>("gone").first())
    }

    @Test
    fun `an album read offline answers from the disk`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedAlbums(libAlbum("al", name = "On disk")) }
        val remote = FakeRemoteLibrary().apply { online = false }

        assertEquals("On disk", repo(local, remote).getItem<Album>("al").first()?.name)
    }

    @Test
    fun `an album read online writes the row and its tracklist through`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply {
            seedAlbumDetail(AlbumDetail(libAlbum("al", name = "Album"), listOf(libTrack("x", albumId = "al"))))
        }

        val row = repo(local, remote).getItem<Album>("al").firstWhere { it != null }

        assertEquals("Album", row?.name)
        assertTrue("the album row must reach disk", local.albumsById.containsKey("al"))
        assertTrue("the tracklist must reach disk", local.tracksById.containsKey("x"))
    }

    @Test
    fun `playlists read offline answer from the disk`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedPlaylists(libPlaylist("pl", name = "On disk")) }
        val remote = FakeRemoteLibrary().apply { online = false }

        val rows = repo(local, remote).getList(PlaylistList).firstWhere { it.size == 1 }

        assertEquals("On disk", rows.rows()[0].name)
    }

    @Test
    fun `playlists read online write the server's list through`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply { seedPlaylists(libPlaylist("pl", name = "From server")) }

        repo(local, remote).getList(PlaylistList).firstWhere { it.size == 1 }

        assertEquals("From server", local.playlistsById.getValue("pl").name)
    }

    @Test
    fun `refreshing playlists while offline is a non-event`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedPlaylists(libPlaylist("pl", name = "On disk")) }
        val remote = FakeRemoteLibrary().apply { seedPlaylists(libPlaylist("pl", name = "On disk")) }
        val repository = repo(local, remote)

        repository.getList(PlaylistList).firstWhere { it.size == 1 }
        remote.online = false

        repository.refresh(PlaylistList)

        assertEquals("On disk", repository.getList(PlaylistList).first().rows().single().name)
    }

    @Test
    fun `an artist's albums read offline answer from the disk`() = runBlocking {
        val local = FakeLocalLibrary().apply {
            seedAlbums(libAlbum("a1", artistId = "ar", name = "On disk"))
        }
        val remote = FakeRemoteLibrary().apply { online = false }

        val rows = repo(local, remote).getList(AlbumList.Artist("ar")).firstWhere { it.size == 1 }

        assertEquals("On disk", rows.rows()[0].name)
    }

    @Test
    fun `an artist's albums read online write the list and the artist row through`() = runBlocking {
        val local = FakeLocalLibrary()
        val artist = libArtist("ar", name = "Band")
        val remote = FakeRemoteLibrary().apply {
            seedArtistDetail(ArtistDetail(artist, listOf(libAlbum("a1", artistId = "ar"))))
        }

        repo(local, remote).getList(AlbumList.Artist("ar")).firstWhere { it.size == 1 }

        assertTrue("the albums must reach disk", local.albumsById.containsKey("a1"))
        assertNotNull("the artist row must reach disk too", local.artistsById["ar"])
    }

    @Test
    fun `an artist's albums whose list is unchanged still persist the artist row`() = runBlocking {
        val local = FakeLocalLibrary()
        val album = libAlbum("a1", artistId = "ar")
        local.seedAlbums(album)
        val remote = FakeRemoteLibrary().apply {
            seedArtistDetail(ArtistDetail(libArtist("ar", name = "Band"), listOf(album)))
        }

        repo(local, remote).getList(AlbumList.Artist("ar")).firstWhere { it.size == 1 }

        awaitUntil { local.artistsById["ar"] != null }
        assertNotNull(
            "the artist row must reach disk even when the album list did not change",
            local.artistsById["ar"],
        )
    }

    @Test
    fun `refreshing an artist's albums while offline is a non-event`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedAlbums(libAlbum("a1", artistId = "ar")) }
        val artist = libArtist("ar", name = "Band")
        val remote = FakeRemoteLibrary().apply {
            seedArtistDetail(ArtistDetail(artist, listOf(libAlbum("a1", artistId = "ar"))))
        }
        val repository = repo(local, remote)

        repository.getList(AlbumList.Artist("ar")).firstWhere { it.size == 1 }
        remote.online = false

        repository.refresh(AlbumList.Artist("ar"))

        assertEquals(1, repository.getList(AlbumList.Artist("ar")).first().size)
    }

    @Test
    fun `a playlist read writes the playlist and its entries through`() = runBlocking {
        val local = FakeLocalLibrary()
        val tracks = listOf(libTrack("e0"), libTrack("e1"))
        val remote = FakeRemoteLibrary().apply {
            seedPlaylistDetail(PlaylistDetail(libPlaylist("pl", name = "Mix"), tracks))
        }

        repo(local, remote).getItem<Playlist>("pl").firstWhere { it != null }

        assertEquals("Mix", local.playlistsById.getValue("pl").name)
        assertEquals(listOf("e0", "e1"), local.playlistEntries["pl"])
    }
}
