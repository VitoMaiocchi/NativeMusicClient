package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import androidx.room.Room
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The cache has to be orderable by every [SortType] on its own: sorting is what
 * lets a list survive the server being away, and the entities carry one column
 * per sort key for exactly that. This pins each column to its [SortType].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalSortTest {

    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    private val library = RoomLocalLibrary(db)

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `tracks sort by every sort type and order`() = runBlocking {
        library.putTracks(IDS.map(::track))
        for (sort in SortType.entries) {
            for (order in SortOrder.entries) {
                val ids = library.sortedTracks(sort, order, 0, 10).map { it.id }
                assertEquals("$sort/$order", expected(sort, order), ids)
            }
        }
    }

    @Test
    fun `albums sort by every sort type and order`() = runBlocking {
        library.putAlbums(IDS.map(::album))
        for (sort in SortType.entries) {
            for (order in SortOrder.entries) {
                val ids = library.sortedAlbums(sort, order, 0, 10).map { it.id }
                assertEquals("$sort/$order", expected(sort, order), ids)
            }
        }
    }

    @Test
    fun `artists sort by every sort type and order`() = runBlocking {
        library.putArtists(IDS.map(::artist))
        for (sort in SortType.entries) {
            for (order in SortOrder.entries) {
                val ids = library.sortedArtists(sort, order, 0, 10).map { it.id }
                assertEquals("$sort/$order", expected(sort, order), ids)
            }
        }
    }

    @Test
    fun `sorting pages by offset and limit`() = runBlocking {
        library.putTracks(IDS.map(::track))
        // DESC by play count is b, c, a.
        assertEquals(
            listOf("b"),
            library.sortedTracks(SortType.MOST_PLAYED, SortOrder.DESCENDING, 0, 1).map { it.id },
        )
        assertEquals(
            listOf("c"),
            library.sortedTracks(SortType.MOST_PLAYED, SortOrder.DESCENDING, 1, 1).map { it.id },
        )
    }

    @Test
    fun `a tracklist page is stored with its order, tail and total`() = runBlocking {
        library.saveTrackListPage("lib", 0, listOf(track("a"), track("b")), serverTotal = 5, replace = true)
        assertEquals(5, library.observeTrackListMeta("lib").first())
        assertEquals(
            listOf(0 to "a", 1 to "b"),
            library.observeTrackListEntries("lib").first().map { it.position to it.trackId },
        )
        assertEquals("a", library.trackIdAt("lib", 0))

        // Appending a later page keeps the existing head and the server total.
        library.saveTrackListPage("lib", 2, listOf(track("c")), serverTotal = null, replace = false)
        assertEquals(5, library.observeTrackListMeta("lib").first())
        assertEquals("c", library.trackIdAt("lib", 2))

        // A refresh rewrites the head and drops everything after it.
        library.saveTrackListPage("lib", 0, listOf(track("c")), serverTotal = 1, replace = true)
        assertEquals(1, library.observeTrackListMeta("lib").first())
        assertNull(library.trackIdAt("lib", 2))
    }

    @Test
    fun `replacing playlists drops the ones the server no longer has`() = runBlocking {
        library.replacePlaylists(listOf(playlist("p1"), playlist("p2")))
        assertEquals(listOf("p1", "p2"), library.observePlaylists().first().map { it.id }.sorted())

        library.replacePlaylists(listOf(playlist("p2")))
        assertEquals(listOf("p2"), library.observePlaylists().first().map { it.id })

        // An empty response must not wipe the cache.
        library.replacePlaylists(emptyList())
        assertEquals(listOf("p2"), library.observePlaylists().first().map { it.id })
    }

    // --- Fixture ---

    private fun expected(sort: SortType, order: SortOrder): List<String> =
        VALUES.getValue(sort).entries.sortedBy { it.value }.let { ascending ->
            (if (order == SortOrder.ASCENDING) ascending else ascending.reversed()).map { it.key }
        }

    private fun track(id: String) = LibTrack(
        id = id,
        title = id,
        artist = "artist",
        artistId = "artist",
        albumId = "album",
        coverArt = id,
        userRating = VALUES.getValue(SortType.TOP_RATED).getValue(id).toInt(),
        duration = 60.seconds,
        playCount = VALUES.getValue(SortType.MOST_PLAYED).getValue(id),
        playDate = VALUES.getValue(SortType.RECENTLY_LISTENED).getValue(id),
        createdAt = VALUES.getValue(SortType.RECENTLY_ADDED).getValue(id),
        starredAt = VALUES.getValue(SortType.STARRED_DATE).getValue(id),
    )

    private fun album(id: String) = LibAlbum(
        id = id,
        name = id,
        artist = "artist",
        artistId = "artist",
        coverArt = id,
        userRating = VALUES.getValue(SortType.TOP_RATED).getValue(id).toInt(),
        playCount = VALUES.getValue(SortType.MOST_PLAYED).getValue(id),
        playDate = VALUES.getValue(SortType.RECENTLY_LISTENED).getValue(id),
        createdAt = VALUES.getValue(SortType.RECENTLY_ADDED).getValue(id),
        starredAt = VALUES.getValue(SortType.STARRED_DATE).getValue(id),
    )

    private fun artist(id: String) = LibArtist(
        id = id,
        name = id,
        coverArt = id,
        userRating = VALUES.getValue(SortType.TOP_RATED).getValue(id).toInt(),
        playCount = VALUES.getValue(SortType.MOST_PLAYED).getValue(id),
        playDate = VALUES.getValue(SortType.RECENTLY_LISTENED).getValue(id),
        createdAt = VALUES.getValue(SortType.RECENTLY_ADDED).getValue(id),
        starredAt = VALUES.getValue(SortType.STARRED_DATE).getValue(id),
    )

    private fun playlist(id: String) = LibPlaylist(
        id = id,
        name = id,
        coverArt = id,
        songCount = 1,
        duration = 60.seconds,
    )

    private companion object {
        val IDS = listOf("a", "b", "c")

        // Distinct values per column per row, so an expected order is unambiguous.
        val VALUES = mapOf(
            SortType.MOST_PLAYED to mapOf("a" to 1L, "b" to 3L, "c" to 2L),
            SortType.RECENTLY_LISTENED to mapOf("a" to 10L, "b" to 30L, "c" to 20L),
            SortType.RECENTLY_ADDED to mapOf("a" to 30L, "b" to 10L, "c" to 20L),
            SortType.STARRED_DATE to mapOf("a" to 50L, "b" to 20L, "c" to 40L),
            SortType.TOP_RATED to mapOf("a" to 1L, "b" to 5L, "c" to 3L),
        )
    }
}
