package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.AlbumSort
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.ArtistSort
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.Navidrome
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.SongSort
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.Subsonic
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.SortOrder as NavidromeOrder
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Integration test for the wire layer against a real Navidrome server.
 *
 * Nothing here is mocked: it exercises the salted-token Subsonic client, the
 * Navidrome native client, and the routing in [RemoteMediaLibrary] end to end.
 *
 * Clients are shared across tests because Navidrome rate-limits `/auth/login`
 * and because production holds a single [Navidrome] instance too.
 *
 * Tests that need a non-empty starred/rated library **seed it themselves** and
 * restore the previous state, so they prove something on a server that has
 * never been starred or rated.
 *
 * Skipped unless credentials are supplied as Gradle properties:
 * `-Pnd.host=... -Pnd.user=... -Pnd.pass=...`.
 */
class BackendIntegrationTest {

    private companion object {
        /** Fixed salt: proves auth works with a stable, per-install salt. */
        const val SALT = "0123456789abcdef0123456789abcdef"

        val subsonic: Subsonic by lazy { Subsonic(host, user, pass, SALT) }
        val navidrome: Navidrome by lazy { Navidrome(host, user, pass) }
        val backend: RemoteLibrary by lazy { RemoteMediaLibrary(host, user, pass, SALT) }

        val host: String get() = System.getProperty("nd.host").orEmpty()
        val user: String get() = System.getProperty("nd.user").orEmpty()
        val pass: String get() = System.getProperty("nd.pass").orEmpty()
    }

    private val http = OkHttpClient()

    @Before
    fun setUp() {
        assumeTrue(
            "live credentials not provided (-Pnd.host/-Pnd.user/-Pnd.pass)",
            host.isNotBlank() && user.isNotBlank() && pass.isNotBlank(),
        )
    }

    /** Any song id present on the server; ids are shared by both protocols. */
    private suspend fun sampleTrackId(): String {
        backend.tracksPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "", 0, 5).items
            .firstOrNull()?.let { return it.id }
        subsonic.getStarred2().songs.firstOrNull()?.let { return it.id }
        subsonic.getPlaylists().forEach { playlist ->
            subsonic.getPlaylist(playlist.id)?.entries?.firstOrNull()?.let { return it.id }
        }
        for (query in listOf("a", "e", "o", "the")) {
            subsonic.search3(query, 0, 5, 0, 0, 0, 0).songs.firstOrNull()?.let { return it.id }
        }
        throw AssertionError("no tracks on the test server")
    }

    private fun get(url: String) = http.newCall(Request.Builder().url(url).build()).execute()

    @Test
    fun saltedTokenAuth_works_and_urls_never_carry_the_password() = runBlocking {
        subsonic.ping()

        val stream = subsonic.getStreamUrl("some-id")
        assertTrue("token missing", stream.contains("t="))
        assertTrue("salt missing", stream.contains("s=$SALT"))
        assertFalse("password sent as a parameter", stream.contains("p=$pass"))
        assertFalse("legacy password param leaked", stream.contains("p="))
    }

    @Test
    fun navidromeLogin_and_sorted_album_artist_pages() = runBlocking {
        val (albums, totalAlbums) = navidrome.getAlbums(0, 10, AlbumSort.NAME, NavidromeOrder.ASC)
        assertTrue("no albums returned", totalAlbums > 0)
        val albumNames = albums.map { it.name.orEmpty().lowercase() }
        assertEquals("albums are not sorted by name", albumNames.sorted(), albumNames)

        val (artists, totalArtists) = navidrome.getArtists(0, 10, ArtistSort.NAME, NavidromeOrder.ASC)
        assertTrue("no artists returned", totalArtists > 0)
        val artistNames = artists.map { it.name.orEmpty().lowercase() }
        assertEquals("artists are not sorted by name", artistNames.sorted(), artistNames)
    }

    @Test
    fun navidromeRecencyOrdering_is_respected_in_both_directions() = runBlocking {
        val (asc, total) = navidrome.getSongs(0, 10, SongSort.RECENTLY_ADDED, NavidromeOrder.ASC)
        val ascCreated = asc.map { Instant.parse(it.createdAt!!) }
        assertEquals("ASC is not oldest-first", ascCreated.sorted(), ascCreated)

        val (desc, _) = navidrome.getSongs(0, 10, SongSort.RECENTLY_ADDED, NavidromeOrder.DESC)
        val descCreated = desc.map { Instant.parse(it.createdAt!!) }
        assertEquals("DESC is not newest-first", descCreated.sortedDescending(), descCreated)

        // The newest row is also the very last row when the same sort runs ascending.
        if (total > 10) {
            val (tail, _) = navidrome.getSongs(total - 1, 1, SongSort.RECENTLY_ADDED, NavidromeOrder.ASC)
            assertEquals(desc.first().id, tail.first().id)
        }
    }

    @Test
    fun libraryPage_total_is_the_server_total_and_offsets_do_not_overlap() = runBlocking {
        val page = backend.tracksPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "", 0, 5)
        assertEquals(5, page.items.size)
        assertTrue(
            "total ${page.total} should be the whole library, not one page",
            (page.total ?: 0) > 5,
        )

        val next = backend.tracksPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "", 5, 5)
        assertEquals(5, next.items.size)
        val overlap = page.items.map { it.id }.intersect(next.items.map { it.id }.toSet())
        assertTrue("page 0 and page 1 overlap: $overlap", overlap.isEmpty())
    }

    @Test
    fun album_and_artist_pages_share_one_total_and_do_not_overlap() = runBlocking {
        // The paging source pages by absolute offset and trusts the server total
        // to know where the list ends. That only works while the total is stable
        // and consecutive pages are disjoint; assert both, even under the heavy
        // ties of a TOP_RATED ordering.
        for (sort in SortType.entries) {
            for (order in SortOrder.entries) {
                assertPagesDoNotOverlap(
                    "$sort/$order albums",
                    backend.albumsPage(sort, order, "", 0, 50),
                    { it.id },
                ) { backend.albumsPage(sort, order, "", 50, 50) }
                assertPagesDoNotOverlap(
                    "$sort/$order artists",
                    backend.artistsPage(sort, order, "", 0, 50),
                    { it.id },
                ) { backend.artistsPage(sort, order, "", 50, 50) }
            }
        }
    }

    private fun <T> assertPagesDoNotOverlap(
        label: String,
        first: Page<T>,
        idOf: (T) -> String,
        second: suspend () -> Page<T>,
    ) = runBlocking {
        val total = first.total ?: 0
        if (total <= 50) return@runBlocking
        val next = second()
        assertEquals("$label total changed between pages", total, next.total)
        val ids = first.items.map(idOf)
        val overlap = ids.intersect(next.items.map(idOf).toSet())
        assertTrue("$label pages overlap: $overlap", overlap.isEmpty())
    }

    @Test
    fun every_sort_type_produces_a_paged_collection() = runBlocking {
        for (sort in SortType.entries) {
            for (order in SortOrder.entries) {
                val songs = backend.tracksPage(sort, order, "", 0, 5)
                val albums = backend.albumsPage(sort, order, "", 0, 5)
                val artists = backend.artistsPage(sort, order, "", 0, 5)

                if (sort == SortType.STARRED_DATE) {
                    // The starred set is only as big as what is actually starred.
                    val starred = subsonic.getStarred2()
                    assertEquals("$order starred songs", starred.songs.size, songs.total)
                    assertEquals("$order starred albums", starred.albums.size, albums.total)
                    assertEquals("$order starred artists", starred.artists.size, artists.total)
                } else {
                    assertTrue("empty songs for $sort/$order", songs.items.isNotEmpty())
                    assertTrue("empty albums for $sort/$order", albums.items.isNotEmpty())
                    assertTrue("empty artists for $sort/$order", artists.items.isNotEmpty())
                    assertTrue("no total for $sort/$order", (songs.total ?: 0) > 0)
                }
            }
        }
    }

    @Test
    fun starredDate_returns_only_starred_items_and_honors_order() = runBlocking {
        val candidates = backend.tracksPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "", 0, 2).items
        assertEquals(2, candidates.size)
        val older = candidates[0]
        val newer = candidates[1]

        val olderWasStarred = subsonic.getSong(older.id)!!.starred != null
        val newerWasStarred = subsonic.getSong(newer.id)!!.starred != null
        val albumWasStarred = subsonic.getAlbum(older.albumId)?.starred != null
        val artistWasStarred = subsonic.getArtist(older.artistId)?.starred != null

        try {
            if (!olderWasStarred) { subsonic.star(older.id); delay(1100) }
            if (!newerWasStarred) subsonic.star(newer.id)
            subsonic.star(older.albumId)
            subsonic.star(older.artistId)

            val starred = subsonic.getStarred2()
            val starredSongs = starred.songs.map { it.id }.toSet()
            val starredAlbums = starred.albums.map { it.id }.toSet()
            val starredArtists = starred.artists.map { it.id }.toSet()

            val songs = backend.tracksPage(SortType.STARRED_DATE, SortOrder.DESCENDING, "", 0, 100)
            assertEquals("starred songs are not filtered", starredSongs.size, songs.total)
            assertTrue("unstarred track leaked in", songs.items.all { it.id in starredSongs })
            assertTrue(songs.items.any { it.id == older.id })
            assertTrue(songs.items.any { it.id == newer.id })

            val albums = backend.albumsPage(SortType.STARRED_DATE, SortOrder.DESCENDING, "", 0, 100)
            assertEquals("starred albums are not filtered", starredAlbums.size, albums.total)
            assertTrue("unstarred album leaked in", albums.items.all { it.id in starredAlbums })
            assertTrue(albums.items.any { it.id == older.albumId })

            val artists = backend.artistsPage(SortType.STARRED_DATE, SortOrder.DESCENDING, "", 0, 100)
            assertEquals("starred artists are not filtered", starredArtists.size, artists.total)
            assertTrue("unstarred artist leaked in", artists.items.all { it.id in starredArtists })
            assertTrue(artists.items.any { it.id == older.artistId })

            val desc = songs.items.map { it.id }
            val asc = backend.tracksPage(SortType.STARRED_DATE, SortOrder.ASCENDING, "", 0, 100).items.map { it.id }
            assertEquals("ASC is not the reverse of DESC", desc.reversed(), asc)

            if (!olderWasStarred && !newerWasStarred) {
                assertTrue(
                    "newest star should lead DESC",
                    desc.indexOf(newer.id) < desc.indexOf(older.id),
                )
                assertTrue(
                    "oldest star should lead ASC",
                    asc.indexOf(older.id) < asc.indexOf(newer.id),
                )
            }
        } finally {
            if (!olderWasStarred) subsonic.unstar(older.id)
            if (!newerWasStarred) subsonic.unstar(newer.id)
            if (!albumWasStarred) subsonic.unstar(older.albumId)
            if (!artistWasStarred) subsonic.unstar(older.artistId)
        }
    }

    @Test
    fun topRatedOrder_reflects_a_seeded_rating() = runBlocking {
        val track = backend.track(sampleTrackId())!!
        val before = subsonic.getSong(track.id)!!.userRating ?: 0
        try {
            subsonic.setRating(track.id, 5)
            val page = backend.tracksPage(SortType.TOP_RATED, SortOrder.DESCENDING, "", 0, 50).items
            val ratedIndex = page.indexOfFirst { it.id == track.id }
            val unratedIndex = page.indexOfFirst { it.userRating == 0 }
            assertTrue("rated track missing from TOP_RATED", ratedIndex >= 0)
            if (unratedIndex >= 0) {
                assertTrue("rating sort ignored the rating", ratedIndex < unratedIndex)
            }
        } finally {
            subsonic.setRating(track.id, before)
        }
    }

    @Test
    fun detail_reads_map_to_domain() = runBlocking {
        val track = backend.track(sampleTrackId())
        assertNotNull("song not found", track)
        assertTrue("blank title", track!!.title.isNotBlank())

        val album = backend.album(track.albumId)
        assertEquals(track.albumId, album.album.id)
        assertTrue("album has no tracks", album.tracks.isNotEmpty())
        assertTrue("album is missing the sample track", album.tracks.any { it.id == track.id })

        val artist = backend.artist(track.artistId)
        assertEquals(track.artistId, artist.artist.id)
        assertTrue("artist has no albums", artist.albums.isNotEmpty())

        val playlists = backend.playlists()
        assertTrue("no playlists returned", playlists.isNotEmpty())
        val detail = backend.playlist(playlists.first().id)
        assertEquals(playlists.first().id, detail.playlist.id)
        assertEquals(
            "playlist songCount does not match returned entries",
            detail.playlist.songCount,
            detail.tracks.size,
        )
    }

    @Test
    fun a_query_narrows_the_sorted_collections() = runBlocking {
        val track = backend.track(sampleTrackId())!!

        val query = track.title.take(3)
        val songs = backend.tracksPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, query, 0, 20)
        assertTrue("no songs for the query", songs.items.isNotEmpty())
        assertTrue(
            "the query must match a song's title from the start",
            songs.items.all { it.title.startsWith(query, ignoreCase = true) },
        )

        val albumQuery = backend.albumsPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "", 0, 1)
            .items.first().name.take(3)
        val albums = backend.albumsPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, albumQuery, 0, 20)
        assertTrue("no albums for the query", albums.items.isNotEmpty())
        assertTrue(
            "the query must match an album's name from the start",
            albums.items.all { it.name.startsWith(albumQuery, ignoreCase = true) },
        )

        val artistQuery = backend.artistsPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "", 0, 1)
            .items.first().name.take(3)
        val artists = backend.artistsPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, artistQuery, 0, 20)
        assertTrue("no artists for the query", artists.items.isNotEmpty())
        assertTrue(
            "the query must match an artist's name from the start",
            artists.items.all { it.name.startsWith(artistQuery, ignoreCase = true) },
        )
    }

    @Test
    fun cover_and_stream_urls_are_actually_servable() = runBlocking {
        val track = backend.track(sampleTrackId())!!

        get(subsonic.getCoverArtUrl(track.coverArt, 64)).use { response ->
            assertTrue("cover HTTP ${response.code}", response.isSuccessful)
            assertTrue(
                "cover content-type ${response.header("Content-Type")}",
                response.header("Content-Type")?.startsWith("image/") == true,
            )
        }

        // Navidrome-synthesized cover ids (README 11): mf-<songId> must resolve too.
        get(subsonic.getCoverArtUrl("mf-${track.id}", 64)).use { response ->
            assertTrue("synthetic cover HTTP ${response.code}", response.isSuccessful)
        }

        val request = Request.Builder()
            .url(subsonic.getStreamUrl(track.id))
            .header("Range", "bytes=0-1023")
            .build()
        http.newCall(request).execute().use { response ->
            assertTrue("stream HTTP ${response.code}", response.isSuccessful)
            val type = response.header("Content-Type").orEmpty()
            assertTrue(
                "stream content-type is not audio ($type)",
                type.startsWith("audio/") || type.startsWith("application/ogg"),
            )
            assertTrue("empty audio body", (response.body?.contentLength() ?: -1L) != 0L)
        }
    }

    @Test
    fun mutations_round_trip_and_restore_previous_state() = runBlocking {
        val id = sampleTrackId()

        val before = subsonic.getSong(id)!!.userRating ?: 0
        val target = if (before == 5) 4 else 5
        subsonic.setRating(id, target)
        assertEquals("rating not applied", target, subsonic.getSong(id)!!.userRating)
        subsonic.setRating(id, before)
        assertEquals("rating not restored", before, subsonic.getSong(id)!!.userRating ?: 0)

        val recent = backend.tracksPage(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "", 0, 50).items
        val unstarred = recent.firstOrNull { subsonic.getSong(it.id)?.starred == null }
        if (unstarred != null) {
            subsonic.star(unstarred.id)
            assertNotNull("star not applied", subsonic.getSong(unstarred.id)!!.starred)
            subsonic.unstar(unstarred.id)
            assertNull("unstar not applied", subsonic.getSong(unstarred.id)!!.starred)
        } else {
            val starred = subsonic.getStarred2().songs.first()
            subsonic.unstar(starred.id)
            assertNull("unstar not applied", subsonic.getSong(starred.id)!!.starred)
            subsonic.star(starred.id)
            assertNotNull("star not restored", subsonic.getSong(starred.id)!!.starred)
        }

        // The real RemoteLibrary path (submission = true). Adds one play to the sample.
        backend.scrobble(id, System.currentTimeMillis())
    }
}
