package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Every cached page must eventually be network-sourced, but the library stays
 * lazy: what the cache holds is handed back at once, while a page the wire has not
 * confirmed is fetched in the background. A page the wire confirmed is served from
 * memory, and a page it could not answer is not hammered while the server is away.
 */
class NetworkContractTest {

    // Ascending by age, so t0 is the first row and expectations read in order.
    private val library = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.ASCENDING)

    private fun repo(local: FakeLocalLibrary, remote: FakeRemoteLibrary) = MediaRepositoryImpl(remote, local, FakeMediaSources())

    private fun tracks(total: Int): List<LibTrack> =
        (0 until total).map { libTrack("t$it", createdAt = it.toLong()) }

    @Test
    fun `a disk-only page is re-fetched in the background until the wire confirms it`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(*tracks(10).toTypedArray()) }
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks(10).toTypedArray()) }

        val rows = repo(local, remote).getTracks(library).firstWhere { it.size == 10 }
        // The length is known from disk and handed back before any row is read.
        assertEquals("the disk's length is handed back at once", 10, rows.size)
        assertEquals("t0", rows[0].observe().last()?.id)

        awaitUntil { remote.trackPageCalls >= 1 }
        val calls = remote.trackPageCalls
        rows[0].observe().last()
        delay(50)
        assertEquals("the wire-confirmed page is not re-fetched", calls, remote.trackPageCalls)
    }

    @Test
    fun `a wire-confirmed page is served from memory as its rows are read`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(*tracks(10).toTypedArray()) }
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks(10).toTypedArray()) }
        val rows = repo(local, remote).getTracks(library).firstWhere { it.size == 10 }

        awaitUntil { remote.trackPageCalls >= 1 }
        val calls = remote.trackPageCalls

        repeat(3) { (0 until 10).forEach { rows[it].observe().last() } }
        delay(50)

        assertEquals("a confirmed page must be served from memory", calls, remote.trackPageCalls)
    }

    @Test
    fun `a page the wire could not answer is not hammered while the server is away`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(*tracks(10).toTypedArray()) }
        val remote = FakeRemoteLibrary().apply { online = false }
        val rows = repo(local, remote).getTracks(library).firstWhere { it.size == 10 }

        // Reading the first row asks the wire once; it fails and the disk answers.
        assertEquals("t0", rows[0].observe().last()?.id)
        val afterFirstRead = remote.trackPageCalls

        rows[0].observe().last()
        rows[1].observe().last()
        delay(50)

        assertEquals("an unreachable page must not be asked again", afterFirstRead, remote.trackPageCalls)
    }

    @Test
    fun `a failed page is retried after a refresh clears the failure`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(*tracks(10).toTypedArray()) }
        val remote = FakeRemoteLibrary().apply { online = false }
        val repository = repo(local, remote)

        repository.refreshTracks(library)
        assertEquals("an offline refresh asks once", 1, remote.trackPageCalls)

        remote.online = true
        repository.refreshTracks(library)

        assertEquals("a refresh lets a failed page be asked again", 2, remote.trackPageCalls)
    }

    // --- The length comes from the wire, not from the disk ---

    @Test
    fun `the list length follows the wire even when disk holds more`() = runBlocking {
        val local = FakeLocalLibrary().apply { seedTracks(*tracks(100).toTypedArray()) }
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks(5).toTypedArray()) }

        val rows = repo(local, remote).getTracks(library).firstWhere { it.size == 5 }

        assertEquals(5, rows.size)
        assertEquals("t0", rows[0].observe().last()?.id)
    }

    // --- The flow re-emits after a refresh ---

    @Test
    @OptIn(DelicateCoroutinesApi::class)
    fun `a refresh re-emits the list with the new row`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks(3).toTypedArray()) }
        val repository = repo(local, remote)

        val emissions = ArrayList<Pair<Int, List<String?>>>()
        val job = GlobalScope.launch {
            repository.getTracks(library).collect { list ->
                emissions += list.size to (0 until list.size).map { (list[it].observe().last() as Track?)?.id }
            }
        }

        awaitUntil { emissions.isNotEmpty() && emissions.last().first == 3 }
        remote.tracks.add(libTrack("late", createdAt = 99))
        repository.refreshTracks(library)
        awaitUntil { emissions.any { it.first == 4 } }
        job.cancel()

        assertEquals(listOf("t0", "t1", "t2", "late"), emissions.last().second)
    }

    @Test
    @OptIn(DelicateCoroutinesApi::class)
    fun `a refresh re-emits when the wire's total grew beyond the first page`() = runBlocking {
        val local = FakeLocalLibrary()
        val remote = FakeRemoteLibrary().apply { seedTrackLists(*tracks(60).toTypedArray()) }
        val repository = repo(local, remote)

        val sizes = ArrayList<Int>()
        val job = GlobalScope.launch {
            repository.getTracks(library).collect { list -> sizes += list.size }
        }

        awaitUntil { sizes.isNotEmpty() && sizes.last() == 60 }
        // A row appended past the first page leaves the head page byte-identical,
        // so only the wire's total can tell the cache that the list moved.
        remote.tracks.add(libTrack("late", createdAt = 99))
        repository.refreshTracks(library)
        awaitUntil { sizes.any { it == 61 } }
        job.cancel()

        assertEquals("the new length must be emitted", 61, sizes.last())
    }

    // --- Not every read has to reach the wire ---

    @Test
    fun `an empty request never reaches the seams`() = runBlocking {
        val remote = FakeRemoteLibrary()
        val rows = repo(FakeLocalLibrary(), remote).getTracks(TrackList.Empty).first()

        assertEquals(0, rows.size)
        assertEquals(0, remote.trackPageCalls)
    }
}
