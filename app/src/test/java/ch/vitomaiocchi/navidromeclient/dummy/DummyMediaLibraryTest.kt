package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlin.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DummyMediaLibraryTest {

    private val library = DummyMediaLibrary()
    private val anySort = TrackList.Library(SortType.MOST_PLAYED, SortOrder.DESCENDING)

    /** Reads every row of a lazy list, which is how its values are checked. */
    private suspend fun <T> entries(list: LazyList<T>): List<T> =
        (0 until list.size).map { list[it].observe().first()!! }

    private suspend fun trackIds(tracks: Flow<LazyList<Track>>) =
        entries(tracks.first()).map { it.id }

    @Test
    fun `every tracklist resolves to the tracks it names`() = runTest {
        assertEquals(DummyData.tracks.map { it.id }, trackIds(library.getTracks(anySort)))

        // Albums are handed out round robin, so album1 holds every 24th track.
        val album1 = trackIds(library.getTracks(TrackList.Album("album1")))
        assertEquals(listOf("track1", "track25", "track49", "track73", "track97"), album1)
        assertEquals(
            DummyData.playlistTracks("playlist3").map { it.id },
            trackIds(library.getTracks(TrackList.Playlist("playlist3"))),
        )
        assertTrue(trackIds(library.getTracks(TrackList.Empty)).isEmpty())
    }

    @Test
    fun `a row observes the track it stands for`() = runTest {
        val row = library.getTracks(anySort).first()[0]
        assertEquals(DummyData.tracks.first(), row.observe().first())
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
    fun `lazy reads deliver the whole list`() = runTest {
        assertEquals(DummyData.albums, entries(library.getAlbums(SortType.TOP_RATED, SortOrder.DESCENDING).first()))
        assertEquals(DummyData.artists, entries(library.getArtists(SortType.TOP_RATED, SortOrder.DESCENDING).first()))
    }

    @Test
    fun `search matches every kind of thing`() = runTest {
        fun results(query: String) = library.search(query)

        val albums = entries(results("Album 5").first())
        assertEquals(1, albums.size)
        assertEquals("Album 5", (albums.single() as SearchResult.AlbumResult).album.name)

        val artists = entries(results("Artist 3").first())
        assertEquals(1, artists.size)
        assertEquals("Artist 3", (artists.single() as SearchResult.ArtistResult).artist.name)

        val playlists = entries(results("Recently").first())
        assertEquals(1, playlists.size)
        assertEquals("Recently Added", (playlists.single() as SearchResult.PlaylistResult).playlist.name)

        val tracks = entries(results("Track 42").first())
        assertEquals(1, tracks.size)
        assertEquals("Track 42", (tracks.single() as SearchResult.TrackResult).track.title)

        assertTrue(entries(results("nothing matches this").first()).isEmpty())
    }

    @Test
    fun `urls carry the id and point nowhere real`() = runTest {
        val cover = library.getImageUrl("album3", 300)
        assertTrue(cover.startsWith("https://dummy.invalid/"))
        assertTrue(cover.contains("album3"))
        assertTrue(library.getAudioStreamUrl("track3").contains("track3"))
    }
}
