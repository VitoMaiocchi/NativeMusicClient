package ch.vitomaiocchi.navidromeclient.mediaSources

import android.content.Context
import android.graphics.Bitmap
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoilMediaSourcesTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun track(coverArt: String) = Track(
        id = "t1",
        title = "Title",
        artist = "Artist",
        coverArt = coverArt,
        artistId = "ar1",
        albumId = "al1",
        userRating = 0,
        duration = Duration.ZERO,
        offline = false,
    )

    /** Uses the internal seam, so no network or real Coil loader is involved. */
    private fun source(
        coverArtUrl: (String, Int) -> String = { id, size -> "http://test/$id/$size" },
        streamUrl: (String) -> String = { id -> "http://test/stream/$id" },
        loader: CoverLoader,
    ) = CoilMediaSources(context, coverArtUrl, streamUrl, loader)

    private fun bitmap() = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

    @Test
    fun `blank cover art loads, is missing, and the loader is never called`() = runTest {
        var called = false
        val source = source(loader = { _, _ -> called = true; null })

        val blank = listOf<CoverArt>(CoverArt.Loading, CoverArt.Missing)
        assertEquals(blank, source.coverArt(track(""), 64).toList())
        assertEquals(blank, source.coverArt(track("   "), 64).toList())
        assertFalse(called)
    }

    @Test
    fun `success emits loading then the ready bitmap`() = runTest {
        val pixels = bitmap()
        val source = source(loader = { _, _ -> pixels })

        val emissions = source.coverArt(track("al-1"), 64).toList()

        assertEquals(2, emissions.size)
        assertEquals(CoverArt.Loading, emissions[0])
        assertSame(pixels, (emissions[1] as CoverArt.Ready).bitmap)
    }

    @Test
    fun `a failed load is missing, not an exception`() = runTest {
        val source = source(loader = { _, _ -> null })

        assertEquals(
            listOf<CoverArt>(CoverArt.Loading, CoverArt.Missing),
            source.coverArt(track("al-1"), 64).toList(),
        )
    }

    @Test
    fun `the url gets the cover id and the requested pixel size`() = runTest {
        val loaded = ArrayList<String>()
        val source = source(
            coverArtUrl = { id, size -> "http://test/$id/$size" },
            loader = { url, _ -> loaded += url; bitmap() },
        )

        source.coverArt(track("al-42"), 300).toList()

        assertEquals(listOf("http://test/al-42/300"), loaded)
    }

    @Test
    fun `a non-positive size is clamped so a request can still be built`() = runTest {
        val loaded = ArrayList<Pair<String, Int>>()
        val source = source(
            coverArtUrl = { id, size -> "http://test/$id/$size" },
            loader = { url, size -> loaded += url to size; bitmap() },
        )

        source.coverArt(track("al-42"), 0).toList()

        assertEquals(listOf("http://test/al-42/1" to 1), loaded)
    }

    @Test
    fun `a playlist cover is fetched at one full size whatever the caller asks`() = runTest {
        // The server generates a playlist cover per request, so the two requests the
        // ui makes for one cover (a small stand-in, then the real one) must be
        // identical or they come back as two different pictures.
        val loaded = ArrayList<Pair<String, Int>>()
        val source = source(
            coverArtUrl = { id, size -> "http://test/$id/$size" },
            loader = { url, size -> loaded += url to size; bitmap() },
        )
        val playlist = Playlist("pl1", "Playlist", "playlist-cover", 3, Duration.ZERO)

        source.coverArt(playlist, 48).toList()
        source.coverArt(playlist, 600).toList()
        source.coverArt(playlist, PLAYLIST_COVER_PIXELS).toList()

        assertEquals(
            listOf("http://test/playlist-cover/$PLAYLIST_COVER_PIXELS" to PLAYLIST_COVER_PIXELS),
            loaded.distinct(),
        )
    }

    @Test
    fun `every entity overload forwards its own cover id`() = runTest {
        val loaded = ArrayList<String>()
        val source = source(loader = { url, _ -> loaded += url; bitmap() })
        val album = Album("al1", "Album", "Artist", "album-cover", "ar1", 0)
        val artist = Artist("ar1", "Artist", "artist-cover")
        val playlist = Playlist("pl1", "Playlist", "playlist-cover", 3, Duration.ZERO)

        source.coverArt(track("track-cover"), 64).toList()
        source.coverArt(album, 64).toList()
        source.coverArt(artist, 64).toList()
        source.coverArt(playlist, 64).toList()

        assertEquals(
            listOf(
                "http://test/track-cover/64",
                "http://test/album-cover/64",
                "http://test/artist-cover/64",
                "http://test/playlist-cover/$PLAYLIST_COVER_PIXELS",
            ),
            loaded,
        )
    }

    @Test
    fun `audio is always the track's stream url`() {
        val source = source(streamUrl = { id -> "http://test/stream/$id" }, loader = { _, _ -> null })

        assertEquals(AudioSource.Network("http://test/stream/t1"), source.audioSource(track("al-1")))
    }
}
