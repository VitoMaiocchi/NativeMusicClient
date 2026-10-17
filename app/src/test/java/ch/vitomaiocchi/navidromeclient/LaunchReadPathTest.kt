package ch.vitomaiocchi.navidromeclient

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import ch.vitomaiocchi.navidromeclient.mediaLibrary.MediaRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The first screen reads the library before the server has answered, and it must
 * survive a server it cannot reach: every read is cache-first, so an offline (or
 * wrong-address) server means an empty cache, not a crash.
 *
 * The address below is a closed port, so the background revalidation fails
 * immediately; a read that surfaces that failure to its collector is a bug.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LaunchReadPathTest {

    private val unreachable = BackendCredentials("http://127.0.0.1:1", "listener", "secret")

    @Test
    fun `every first-screen read degrades to the cache when the server is unreachable`() {
        val repository = MediaRepository(RuntimeEnvironment.getApplication(), unreachable)

        runBlocking {
            withTimeout(30_000) {
                assertTrue(repository.getList(PlaylistList).first().size == 0)
                assertTrue(repository.getList(AlbumList.Artist("nope")).first().size == 0)
                assertTrue(repository.getList(TrackList.Empty).first().size == 0)
                assertTrue(
                    repository.getList(TrackList.Library(SortType.STARRED_DATE, SortOrder.DESCENDING, ""))
                        .first().size == 0
                )
                assertTrue(repository.getList(TrackList.Album("nope")).first().size == 0)
                assertTrue(repository.getList(TrackList.Playlist("nope")).first().size == 0)

                assertNull(repository.getItem<Track>("nope").first())
                assertNull(repository.getItem<Album>("nope").first())
                assertNull(repository.getItem<Artist>("nope").first())
                assertNull(repository.getItem<Playlist>("nope").first())

                // An unreachable server still delivers an empty list; the flow must
                // not surface the failure to its collector.
                assertTrue(
                    repository.getList(AlbumList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, ""))
                        .first().size == 0
                )
                assertTrue(
                    repository.getList(ArtistList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, ""))
                        .first().size == 0
                )
            }
        }
    }
}
