package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.paging

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.CollectionStore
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
 * The read path has to be cache-first per page: a page already in Room is served
 * without a request, and a page the server cannot answer falls back to whatever
 * is cached instead of failing the whole read.
 */
class ScopedCollectionTest {

    @Test
    fun `a window fetches only the pages it does not already hold`() = runBlocking {
        val fetches = mutableListOf<Int>()
        val store = FakeStore<Int>()
        val collection = ScopedCollection(
            key = "test",
            fetchPage = { offset, size ->
                fetches += offset
                Page((offset until offset + size).toList(), TOTAL)
            },
            store = store,
        )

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
    fun `a refresh rewrites the head and remembers the server total`() = runBlocking {
        val store = FakeStore<Int>()
        store.write("test", 0, (0 until PAGE_SIZE).toList())
        store.write("test", PAGE_SIZE, (PAGE_SIZE until 2 * PAGE_SIZE).toList())
        val collection = ScopedCollection(
            key = "test",
            fetchPage = { offset, size -> Page((10_000 + offset until 10_000 + offset + size).toList(), TOTAL) },
            store = store,
        )

        collection.refresh()

        assertEquals(TOTAL, collection.total())
        assertEquals((10_000 until 10_000 + PAGE_SIZE).toList(), collection.window(0, PAGE_SIZE))
        // The tail beyond the fresh head was dropped; reading it fetches again.
        assertEquals(
            (10_000 + PAGE_SIZE until 10_000 + 2 * PAGE_SIZE).toList(),
            collection.window(PAGE_SIZE, PAGE_SIZE),
        )
    }

    @Test
    fun `an unreachable server fails only when there is nothing cached`() = runBlocking {
        val store = FakeStore<Int>()
        val collection = ScopedCollection(
            key = "test",
            fetchPage = { _, _ -> throw IOException("offline") },
            store = store,
        )

        assertThrows(IOException::class.java) { runBlocking { collection.window(0, PAGE_SIZE) } }

        store.write("test", 0, (0 until 10).toList())
        assertEquals((0 until 10).toList(), collection.window(0, PAGE_SIZE))
    }

    @Test
    fun `a window past the known total is empty instead of a request`() = runBlocking {
        val store = FakeStore<Int>()
        store.setTotal("test", TOTAL)
        val fetches = mutableListOf<Int>()
        val collection = ScopedCollection(
            key = "test",
            fetchPage = { offset, size -> fetches += offset; Page(emptyList(), TOTAL) },
            store = store,
        )

        assertEquals(emptyList<Int>(), collection.window(TOTAL, PAGE_SIZE))
        assertEquals(emptyList<Int>(), fetches)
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

    private companion object {
        const val TOTAL = 120
    }

    private class FakeStore<T : Any> : CollectionStore<T> {
        private val entries = sortedMapOf<Int, T>()
        private var serverTotal: Int? = null

        override suspend fun slice(scopeKey: String, offset: Int, size: Int): List<T> =
            (offset until offset + size).mapNotNull { entries[it] }

        override suspend fun cachedCount(scopeKey: String, from: Int, to: Int): Int =
            (from until to).count { entries.containsKey(it) }

        override suspend fun total(scopeKey: String): Int? = serverTotal

        override suspend fun setTotal(scopeKey: String, total: Int) {
            serverTotal = total
        }

        override suspend fun write(scopeKey: String, offset: Int, items: List<T>) {
            items.forEachIndexed { i, item -> entries[offset + i] = item }
        }

        override suspend fun replace(scopeKey: String, items: List<T>) {
            entries.keys.filter { it >= items.size }.forEach { entries.remove(it) }
            items.forEachIndexed { i, item -> entries[i] = item }
        }
    }
}
