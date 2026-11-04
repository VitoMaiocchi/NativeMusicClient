/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that every sort type and order maps to the correct SQLite ordering, and that updates and playlist order survive a round trip.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalSortTest {

    private val library = SqliteLocalLibrary(MusicCache.inMemory(RuntimeEnvironment.getApplication()))

    @Test
    fun `tracks sort by every sort type and order`() = runBlocking {
        library.updateTracks(IDS.map(::track))

        for (sort in SortType.entries) {
            for (order in SortOrder.entries) {
                val ids = library.getTracks(TrackList.Library(sort, order, ""), 0, IDS.size).map { it.id }
                assertEquals("$sort/$order", expected(sort, order), ids)
            }
        }
    }

    @Test
    fun `albums sort by every sort type and order`() = runBlocking {
        library.updateAlbums(IDS.map(::album))

        for (sort in SortType.entries) {
            for (order in SortOrder.entries) {
                val ids = library.getAlbums(AlbumList.Library(sort, order, ""), 0, IDS.size).map { it.id }
                assertEquals("$sort/$order", expected(sort, order), ids)
            }
        }
    }

    @Test
    fun `artists sort by every sort type and order`() = runBlocking {
        library.updateArtists(IDS.map(::artist))

        for (sort in SortType.entries) {
            for (order in SortOrder.entries) {
                val ids = library.getArtists(ArtistList.Library(sort, order, ""), 0, IDS.size).map { it.id }
                assertEquals("$sort/$order", expected(sort, order), ids)
            }
        }
    }

    @Test
    fun `a starred list only holds rows that carry a starred date`() = runBlocking {
        library.updateTracks(IDS.map(::track).map { if (it.id == "a") it.copy(starredAt = null) else it })
        library.updateAlbums(IDS.map(::album).map { if (it.id == "a") it.copy(starredAt = null) else it })
        library.updateArtists(IDS.map(::artist).map { if (it.id == "a") it.copy(starredAt = null) else it })

        for (order in SortOrder.entries) {
            val expected = if (order == SortOrder.ASCENDING) listOf("b", "c") else listOf("c", "b")
            assertEquals(expected, library.getTracks(TrackList.Library(SortType.STARRED_DATE, order, ""), 0, 10).map { it.id })
            assertEquals(expected, library.getAlbums(AlbumList.Library(SortType.STARRED_DATE, order, ""), 0, 10).map { it.id })
            assertEquals(expected, library.getArtists(ArtistList.Library(SortType.STARRED_DATE, order, ""), 0, 10).map { it.id })
        }

        assertEquals(2, library.getTracksSize(TrackList.Library(SortType.STARRED_DATE, SortOrder.ASCENDING, "")))
        assertEquals(2, library.getAlbumsSize(AlbumList.Library(SortType.STARRED_DATE, SortOrder.ASCENDING, "")))
        assertEquals(2, library.getArtistsSize(ArtistList.Library(SortType.STARRED_DATE, SortOrder.ASCENDING, "")))
        assertEquals(3, library.getTracksSize(TrackList.Library(SortType.MOST_PLAYED, SortOrder.ASCENDING, "")))
    }

    @Test
    fun `a starred search keeps both the starred and the query filter`() = runBlocking {
        library.updateTracks(IDS.map(::track).map {
            when (it.id) {
                "a" -> it.copy(title = "Hello", starredAt = 1)
                "b" -> it.copy(title = "Hello", starredAt = null)
                else -> it
            }
        })

        val list = TrackList.Library(SortType.STARRED_DATE, SortOrder.DESCENDING, "Hello")

        assertEquals(listOf("a"), library.getTracks(list, 0, 10).map { it.id })
        assertEquals(1, library.getTracksSize(list))
    }

    @Test
    fun `a playlist reads back its own order and an album filters by albumId`() = runBlocking {
        val tracks = IDS.map(::track)
        library.updateTracks(tracks)
        library.updatePlaylistContent(playlist("p1"), listOf(tracks[2], tracks[0], tracks[1]))

        assertEquals(listOf("c", "a", "b"), library.getTracks(TrackList.Playlist("p1"), 0, IDS.size).map { it.id })
        assertEquals(IDS, library.getTracks(TrackList.Album("album"), 0, IDS.size).map { it.id })
        assertEquals(emptyList<String>(), library.getTracks(TrackList.Album("nope"), 0, IDS.size).map { it.id })
    }

    @Test
    fun `an updated row replaces the one with the same id`() = runBlocking {
        library.updateTracks(listOf(track("a")))
        library.updateTracks(listOf(track("a").copy(title = "renamed")))

        val tracks = library.getTracks(TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, ""), 0, IDS.size)
        assertEquals(1, tracks.size)
        assertEquals("renamed", tracks.single().title)
    }

    @Test
    fun `a query filters the cached rows by name, per type`() = runBlocking {
        library.updateTracks(listOf(track("a").copy(title = "Hello"), track("b").copy(title = "World")))
        library.updateAlbums(listOf(album("a").copy(name = "Hello Album"), album("b")))
        library.updateArtists(listOf(artist("c").copy(name = "Hello Artist"), artist("a")))

        val sort = SortType.RECENTLY_ADDED
        val order = SortOrder.ASCENDING
        assertEquals(
            listOf("a"),
            library.getTracks(TrackList.Library(sort, order, "Hello"), 0, 100).map { it.id },
        )
        assertEquals(
            listOf("a"),
            library.getAlbums(AlbumList.Library(sort, order, "Hello"), 0, 100).map { it.id },
        )
        assertEquals(
            listOf("c"),
            library.getArtists(ArtistList.Library(sort, order, "Hello"), 0, 100).map { it.id },
        )
    }

    @Test
    fun `artistAlbums returns one artist's albums`() = runBlocking {
        library.updateAlbums(
            listOf(
                album("a").copy(artistId = "artist-x"),
                album("b").copy(artistId = "artist-y"),
                album("c").copy(artistId = "artist-x"),
            ),
        )

        assertEquals(
            listOf("a", "c"),
            library.getAlbums(AlbumList.Artist("artist-x"), 0, IDS.size).map { it.id }.sorted(),
        )
        assertEquals(emptyList<String>(), library.getAlbums(AlbumList.Artist("nope"), 0, IDS.size).map { it.id })
    }

    @Test
    fun `playlists read back by name`() = runBlocking {
        library.updatePlaylists(listOf(playlist("p2").copy(name = "Bravo"), playlist("p1").copy(name = "alpha")))

        assertEquals(listOf("p1", "p2"), library.getPlaylists().map { it.id })
    }

    @Test
    fun `equal sort keys fall back to the id so paging stays stable`() = runBlocking {
        library.updatePlaylists(listOf(playlist("b").copy(name = "Same"), playlist("a").copy(name = "Same")))
        assertEquals(listOf("a", "b"), library.getPlaylists().map { it.id })

        library.updateAlbums(
            listOf(
                album("b").copy(name = "Same", artistId = "artist-x"),
                album("a").copy(name = "Same", artistId = "artist-x"),
            ),
        )
        assertEquals(
            listOf("a", "b"),
            library.getAlbums(AlbumList.Artist("artist-x"), 0, 2).map { it.id },
        )
    }

    @Test
    fun `a missing row reads as null`() = runBlocking {
        assertNull(library.track("nope"))
        assertNull(library.album("nope"))
        assertNull(library.artist("nope"))
        assertNull(library.playlist("nope"))
    }

    @Test
    fun `a page slices the list a whole read would give`() = runBlocking {
        library.updateTracks(IDS.map(::track))
        library.updateAlbums(IDS.map(::album))
        library.updateArtists(IDS.map(::artist))

        val sort = SortType.STARRED_DATE
        val order = SortOrder.DESCENDING
        val whole = library.getTracks(TrackList.Library(sort, order, ""), 0, IDS.size).map { it.id }

        assertEquals(whole.take(2), library.getTracks(TrackList.Library(sort, order, ""), 0, 2).map { it.id })
        assertEquals(whole.drop(2), library.getTracks(TrackList.Library(sort, order, ""), 2, 2).map { it.id })
        assertEquals(
            library.getAlbums(AlbumList.Library(sort, order, ""), 0, IDS.size).map { it.id }.drop(1),
            library.getAlbums(AlbumList.Library(sort, order, ""), 1, 2).map { it.id },
        )
        assertEquals(
            library.getArtists(ArtistList.Library(sort, order, ""), 0, IDS.size).map { it.id }.drop(1),
            library.getArtists(ArtistList.Library(sort, order, ""), 1, 2).map { it.id },
        )
    }

    @Test
    fun `the size is the length of the list`() = runBlocking {
        library.updateTracks(IDS.map(::track))
        library.updateAlbums(IDS.map(::album).map { if (it.id == "a") it.copy(name = "Hello Album") else it })
        library.updateArtists(IDS.map(::artist))
        library.updatePlaylistContent(playlist("p1"), listOf(track("c"), track("a")))

        assertEquals(0, library.getTracksSize(TrackList.Empty))
        assertEquals(IDS.size, library.getTracksSize(TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "")))
        assertEquals(IDS.size, library.getTracksSize(TrackList.Album("album")))
        assertEquals(0, library.getTracksSize(TrackList.Album("nope")))
        assertEquals(2, library.getTracksSize(TrackList.Playlist("p1")))
        assertEquals(IDS.size, library.getAlbumsSize(AlbumList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "")))
        assertEquals(IDS.size, library.getArtistsSize(ArtistList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "")))
        assertEquals(
            1,
            library.getAlbumsSize(AlbumList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING, "Hello")),
        )
    }

    @Test
    fun `a search ignores spaces around the term`() = runBlocking {
        library.updateTracks(IDS.map(::track).map { if (it.id == "a") it.copy(title = "Hello Track") else it })
        library.updateAlbums(IDS.map(::album).map { if (it.id == "a") it.copy(name = "Hello Album") else it })

        val sort = SortType.RECENTLY_ADDED
        val order = SortOrder.ASCENDING

        assertEquals(listOf("a"), library.getTracks(TrackList.Library(sort, order, " Hello "), 0, IDS.size).map { it.id })
        assertEquals(1, library.getTracksSize(TrackList.Library(sort, order, " Hello ")))
        assertEquals(listOf("a"), library.getAlbums(AlbumList.Library(sort, order, "  Hello"), 0, IDS.size).map { it.id })
        assertEquals(1, library.getAlbumsSize(AlbumList.Library(sort, order, "Hello  ")))
    }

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

        val VALUES = mapOf(
            SortType.MOST_PLAYED to mapOf("a" to 1L, "b" to 3L, "c" to 2L),
            SortType.RECENTLY_LISTENED to mapOf("a" to 10L, "b" to 30L, "c" to 20L),
            SortType.RECENTLY_ADDED to mapOf("a" to 30L, "b" to 10L, "c" to 20L),
            SortType.STARRED_DATE to mapOf("a" to 50L, "b" to 20L, "c" to 40L),
            SortType.TOP_RATED to mapOf("a" to 1L, "b" to 5L, "c" to 3L),
        )
    }
}
