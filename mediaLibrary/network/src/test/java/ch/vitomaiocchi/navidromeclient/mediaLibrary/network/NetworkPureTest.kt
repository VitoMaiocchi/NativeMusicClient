/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Unit tests the pure Subsonic URL building and DTO to Lib* mapping without a server.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import java.security.MessageDigest
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPureTest {
    @Test
    fun coverArtUrlCarriesSubsonicAuthenticationAndParameters() {
        val api = SubsonicApi("https://music.example.com/", "user", "secret") { SALT }
        val url = api.coverArtUrl("al-42", 300)

        assertTrue(url.startsWith("https://music.example.com/rest/getCoverArt?"))
        assertTrue(url.contains("u=user"))
        assertTrue(url.contains("s=$SALT"))
        assertTrue(url.contains("t=${md5("secret$SALT")}"))
        assertTrue(url.contains("v=1.16.1"))
        assertTrue(url.contains("c=NavidromeClient"))
        assertTrue(url.contains("f=json"))
        assertTrue(url.contains("id=al-42"))
        assertTrue(url.contains("size=300"))
    }

    @Test
    fun streamUrlCarriesTrackId() {
        val api = SubsonicApi("https://music.example.com", "user", "secret") { SALT }
        val url = api.streamUrl("song 1")

        assertTrue(url.startsWith("https://music.example.com/rest/stream?"))
        assertTrue(url.contains("id=song%201"))
    }

    @Test
    fun subsonicSongMapsAllFields() {
        val dto = SubsonicSongDto(
            id = "s1",
            title = "Song",
            albumId = "al1",
            artist = "Artist",
            artistId = "ar1",
            track = 3,
            year = 1999,
            coverArt = null,
            size = 1234,
            duration = 61,
            playCount = 2,
            played = "2024-01-02T03:04:05Z",
            discNumber = 1,
            created = "2023-01-02T03:04:05Z",
            starred = "2024-01-03T00:00:00Z",
            userRating = 4,
        )

        val track = dto.toLibTrack()
        assertEquals("s1", track.id)
        assertEquals("Song", track.title)
        assertEquals("Artist", track.artist)
        assertEquals("ar1", track.artistId)
        assertEquals("al1", track.albumId)
        assertEquals("al1", track.coverArt)
        assertEquals(4, track.userRating)
        assertEquals(61.seconds, track.duration)
        assertEquals(2L, track.playCount)
        assertEquals(Instant.parse("2024-01-02T03:04:05Z").toEpochMilli(), track.playDate)
        assertEquals(Instant.parse("2023-01-02T03:04:05Z").toEpochMilli(), track.createdAt)
        assertEquals(Instant.parse("2024-01-03T00:00:00Z").toEpochMilli(), track.starredAt)
        assertEquals(3, track.trackNumber)
        assertEquals(1, track.discNumber)
        assertEquals(1999, track.year)
        assertEquals(1234L, track.size)
    }

    @Test
    fun subsonicPlaylistMapsDurationAndOwner() {
        val dto = SubsonicPlaylistDto(
            id = "p1",
            name = "Mix",
            owner = "me",
            songCount = 2,
            duration = 90,
            created = "2024-01-01T00:00:00Z",
            changed = "2024-01-02T00:00:00Z",
            coverArt = null,
        )

        val playlist = dto.toLibPlaylist()
        assertEquals("p1", playlist.id)
        assertEquals("Mix", playlist.name)
        assertEquals("p1", playlist.coverArt)
        assertEquals(2, playlist.songCount)
        assertEquals(90.seconds, playlist.duration)
        assertEquals(Instant.parse("2024-01-01T00:00:00Z").toEpochMilli(), playlist.createdAt)
        assertEquals(Instant.parse("2024-01-02T00:00:00Z").toEpochMilli(), playlist.updatedAt)
        assertEquals("me", playlist.ownerName)
    }

    @Test
    fun navidromeAlbumUsesPrefixedCoverArtAndMaxYear() {
        val dto = NavidromeAlbumDto(
            id = "a1",
            name = "Album",
            albumArtist = "Artist",
            albumArtistId = "ar1",
            maxYear = 2001,
            minYear = 1999,
            songCount = 10,
            playCount = 5,
            playDate = "2024-01-02T03:04:05Z",
            rating = 3,
            starredAt = null,
            createdAt = "2023-01-02T03:04:05Z",
        )

        val album = dto.toLibAlbum()
        assertEquals("a1", album.id)
        assertEquals("Album", album.name)
        assertEquals("Artist", album.artist)
        assertEquals("ar1", album.artistId)
        assertEquals("al-a1", album.coverArt)
        assertEquals(3, album.userRating)
        assertEquals(5L, album.playCount)
        assertEquals(Instant.parse("2024-01-02T03:04:05Z").toEpochMilli(), album.playDate)
        assertEquals(Instant.parse("2023-01-02T03:04:05Z").toEpochMilli(), album.createdAt)
        assertNull(album.starredAt)
        assertEquals(10, album.songCount)
        assertEquals(2001, album.year)
    }

    @Test
    fun navidromeSongUsesMediaFileCoverArtAndSeconds() {
        val dto = NavidromeSongDto(
            id = "s1",
            title = "Song",
            artist = "Artist",
            artistId = "ar1",
            albumArtist = null,
            albumArtistId = null,
            albumId = "a1",
            trackNumber = 2,
            discNumber = 1,
            year = 2000,
            size = 999,
            duration = 12.9,
            playCount = 4,
            playDate = null,
            rating = 2,
            starredAt = null,
            createdAt = null,
        )

        val track = dto.toLibTrack()
        assertEquals("mf-s1", track.coverArt)
        assertEquals("Artist", track.artist)
        assertEquals("ar1", track.artistId)
        assertEquals("a1", track.albumId)
        assertEquals(12.seconds, track.duration)
        assertEquals(4L, track.playCount)
        assertEquals(2, track.userRating)
    }

    private fun md5(input: String): String =
        MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private companion object {
        const val SALT = "abcdefghijkl"
    }
}
