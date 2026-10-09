package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.paging

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The read path has to be cache-first per page: a page already in the cache is
 * served without a request, and a page the server cannot answer falls back to
 * whatever is cached instead of failing the whole read.
 */
class ScopedCollectionTest {

    @Test
    fun `a window fetches only the pages it does not already hold`() = runBlocking {
        val fetches = mutableListOf<Int>()
        val cache = FakeCache<Int>()
        val collection = collection("window", cache, fetches)

        assertEquals((0 until 20).toList(), collection.window(0, 20))
        // The rest of page 0 came with the first fetch, so this is cache-only.
        assertEquals((20 until 40).toList(), collection.window(20, 20))
        assertEquals(listOf(0), fetches)

        // Crossing into page 1 costs exactly one more request.
        assertEquals((0 until 60).toList(), collection.window(0, 60))
        assertEquals(listOf(0, PAGE_SIZE), fetches)
        assertEquals(TOTAL, collection.total())
    }

    @Test
    fun `a refresh re-reads offset 0 and remembers the server total`() = runBlocking {
        val fetches = mutableListOf<Int>()
        val collection = collection("refresh", FakeCache(), fetches)

        // A read before the refresh loads page 0 and learns the total.
        assertEquals((0 until PAGE_SIZE).toList(), collection.window(0, PAGE_SIZE))
        assertEquals(listOf(0), fetches)

        collection.refresh()

        assertEquals(listOf(0, 0), fetches)
        assertEquals(TOTAL, collection.total())
        // The head was rewritten, so it is served without another request.
        assertEquals((0 until PAGE_SIZE).toList(), collection.window(0, PAGE_SIZE))
        // The page behind it was dropped by the refresh, so reading it fetches again.
        assertEquals((PAGE_SIZE until 2 * PAGE_SIZE).toList(), collection.window(PAGE_SIZE, PAGE_SIZE))
        assertEquals(listOf(0, 0, PAGE_SIZE), fetches)
    }

    @Test
    fun `an unreachable server fails only when there is nothing cached`() = runBlocking {
        val cache = FakeCache<Int>()
        val collection = ScopedCollection(
            key = "offline",
            fetchPage = { _, _ -> throw IOException("offline") },
            storePage = { cache.write(it.items) },
            readPage = { offset, size -> cache.read(offset, size) },
            readSize = { cache.size() },
        )

        assertThrows(IOException::class.java) { runBlocking { collection.window(0, PAGE_SIZE) } }

        cache.write((0 until 10).toList())
        assertEquals((0 until 10).toList(), collection.window(0, PAGE_SIZE))
    }

    @Test
    fun `a window past the known total is empty instead of a request`() = runBlocking {
        val fetches = mutableListOf<Int>()
        val collection = collection("past-total", FakeCache(), fetches)

        collection.refresh()
        val after = fetches.size

        assertEquals(emptyList<Int>(), collection.window(TOTAL, PAGE_SIZE))
        assertEquals(after, fetches.size)
    }

    /**
     * The cold-cache case: the first list has no length at all, and the refresh
     * that fills it in lands while the consumer is still busy with that first
     * list, before it can subscribe for changes. A signal that is only an event
     * is missed there and the grid stays empty; the version has to be state.
     */
    @Test
    fun `a refresh that lands while the first list is still being collected is not lost`() = runBlocking {
        val collection = FakeCollection("slow-collector")
        val lengths = CopyOnWriteArrayList<Int>()

        val job = launch(Dispatchers.Default) {
            collection.asLazyList { it }.collect { list ->
                lengths += list.size
                // Stand in for a slow first frame: the refresh lands in here,
                // after the list was built but before the collector subscribes.
                if (lengths.size == 1) delay(300)
            }
        }

        val first = withTimeoutOrNull(5_000) {
            while (lengths.isEmpty()) delay(5)
            lengths.first()
        }
        collection.setTotal(TOTAL)
        collection.version.value = 1
        val grew = withTimeoutOrNull(5_000) {
            while (lengths.size < 2) delay(5)
            lengths[1]
        }
        job.cancel()

        assertEquals(0, first)
        assertTrue("the list never grew after the refresh", grew == TOTAL)
    }

    /** Just enough collection to drive [asLazyList]; windows are never read here. */
    private class FakeCollection(
        override val key: String,
        override val version: MutableStateFlow<Long> = MutableStateFlow(0L),
    ) : PagedCollection<Int> {
        private var length = 0

        fun setTotal(value: Int) {
            length = value
        }

        override suspend fun total(): Int = length
        override suspend fun window(offset: Int, size: Int): List<Int> = emptyList()
        override suspend fun refresh() = Unit
    }

    /** Rows, ordered the way the cache would order them: by their own key. */
    private class FakeCache<T : Comparable<T>> {
        private val rows = sortedSetOf<T>()

        fun write(items: List<T>) {
            rows += items
        }

        fun read(offset: Int, size: Int): List<T> = rows.toList().drop(offset).take(size)

        fun size(): Int = rows.size
    }

    private fun collection(
        key: String,
        cache: FakeCache<Int>,
        fetches: MutableList<Int>,
    ) = ScopedCollection(
        key = key,
        fetchPage = { offset, size ->
            fetches += offset
            Page((offset until minOf(offset + size, TOTAL)).toList(), TOTAL)
        },
        storePage = { cache.write(it.items) },
        readPage = { offset, size -> cache.read(offset, size) },
        readSize = { cache.size() },
    )

    private companion object {
        const val TOTAL = 120
    }
}
