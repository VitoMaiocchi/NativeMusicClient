package ch.vitomaiocchi.navidromeclient.dummy

import androidx.paging.testing.asSnapshot
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.TrackListItem
import kotlinx.coroutines.flow.first
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(androidx.paging.ExperimentalPagingApi::class)
class DummyMediaLibraryTest {

    private val library = DummyMediaLibrary()
    private val anySort = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING)

    private suspend fun idsOf(tracks: Flow<List<TrackListItem>>) =
        tracks.first().map { it.fetch().first()?.id }

    @Test
    fun `every tracklist resolves to the tracks it names`() = runTest {
        assertEquals(DummyData.tracks.map { it.id }, idsOf(library.getTracks(anySort)))

        // Albums are handed out round robin, so album1 holds every 24th track.
        val album1 = idsOf(library.getTracks(TrackList.Album("album1")))
        assertEquals(listOf("track1", "track25", "track49", "track73", "track97"), album1)
        assertEquals(
            DummyData.playlistTracks("playlist3").map { it.id },
            idsOf(library.getTracks(TrackList.Playlist("playlist3"))),
        )
        assertTrue(idsOf(library.getTracks(TrackList.Empty)).isEmpty())
    }

    @Test
    fun `a row fetches the track it stands for`() = runTest {
        val row = library.getTracks(anySort).first().first()
        assertEquals(DummyData.tracks.first(), row.fetch().first())
    }

    @Test
    fun `playlists agree with their own tracklists`() = runTest {
        val playlists = library.getPlaylists().first()
        assertEquals(6, playlists.size)
        playlists.forEach { playlist ->
            assertEquals(playlist.id, DummyData.playlistTracks(playlist.id).size, playlist.songCount)
            assertTrue("${playlist.name} has no duration", playlist.duration > Duration.ZERO)
            assertEquals(
                DummyData.playlistTracks(playlist.id).fold(Duration.ZERO) { acc, t -> acc + t.duration },
                playlist.duration,
            )
        }
    }

    @Test
    fun `artists only get their own albums`() = runTest {
        DummyData.artists.forEach { artist ->
            val albums = library.artistAlbums(artist.id).first()
            assertEquals(3, albums.size)
            assertTrue(albums.all { it.artistId == artist.id })
        }
    }

    @Test
    fun `lookups find the thing and return null for anything else`() = runTest {
        assertEquals("Album 7", library.album("album7").first()?.name)
        assertEquals("Track 7", library.track("track7").first()?.title)
        assertEquals("Artist 7", library.artist("artist7").first()?.name)
        assertEquals("Recently Added", library.playlist("playlist1").first()?.name)

        assertNull(library.album("nope").first())
        assertNull(library.track("nope").first())
        assertNull(library.artist("nope").first())
        assertNull(library.playlist("nope").first())
    }

    @Test
    fun `paged reads deliver the whole list`() = runTest {
        assertEquals(DummyData.albums, library.getAlbums(SortType.TOP_RATED, SortOrder.DESCENDING).asSnapshot())
        assertEquals(DummyData.artists, library.getArtists(SortType.TOP_RATED, SortOrder.DESCENDING).asSnapshot())
    }

    @Test
    fun `search matches every kind of thing`() = runTest {
        fun results(query: String) = library.search(query)

        val albums = results("Album 5").asSnapshot()
        assertEquals(1, albums.size)
        assertEquals("Album 5", (albums.single() as SearchResult.AlbumResult).album.name)

        val artists = results("Artist 3").asSnapshot()
        assertEquals(1, artists.size)
        assertEquals("Artist 3", (artists.single() as SearchResult.ArtistResult).artist.name)

        val playlists = results("Recently").asSnapshot()
        assertEquals(1, playlists.size)
        assertEquals("Recently Added", (playlists.single() as SearchResult.PlaylistResult).playlist.name)

        val tracks = results("Track 42").asSnapshot()
        assertEquals(1, tracks.size)
        assertEquals("Track 42", (tracks.single() as SearchResult.TrackResult).track.title)

        assertTrue(results("nothing matches this").asSnapshot().isEmpty())
    }

    @Test
    fun `urls carry the id and point nowhere real`() = runTest {
        val cover = library.getImageUrl("album3", 300)
        assertTrue(cover.startsWith("https://dummy.invalid/"))
        assertTrue(cover.contains("album3"))
        assertTrue(library.getAudioStreamUrl("track3").contains("track3"))
    }
}
