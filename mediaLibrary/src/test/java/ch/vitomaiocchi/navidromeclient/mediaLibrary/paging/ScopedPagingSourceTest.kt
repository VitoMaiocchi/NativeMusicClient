package ch.vitomaiocchi.navidromeclient.mediaLibrary.paging

import androidx.paging.PagingSource
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression for the album grid stopping at the last fetched page. The server
 * tells us how long the list is, so a load must report the *whole* length around
 * it; without that Paging has no room to place the not-yet-loaded albums and the
 * grid cannot be scrolled into them.
 */
class ScopedPagingSourceTest {

    @Test
    fun `a load on a partially cached list still reports the server length around it`() = runBlocking {
        val collection = FakeCollection(TOTAL)
        val source = ScopedPagingSource(collection)

        val page = source.load(PagingSource.LoadParams.Refresh(key = 0, loadSize = PAGE_SIZE, placeholdersEnabled = true))
            as PagingSource.LoadResult.Page

        assertEquals((0 until PAGE_SIZE).toList(), page.data)
        assertEquals(0, page.itemsBefore)
        assertEquals(TOTAL - PAGE_SIZE, page.itemsAfter)
        assertEquals(PAGE_SIZE, page.nextKey)
        assertNull(page.prevKey)
    }

    @Test
    fun `the next page is asked for at the offset it belongs to`() = runBlocking {
        val collection = FakeCollection(TOTAL)
        val source = ScopedPagingSource(collection)

        val page = source.load(PagingSource.LoadParams.Append(key = PAGE_SIZE, loadSize = PAGE_SIZE, placeholdersEnabled = true)) as PagingSource.LoadResult.Page

        assertEquals((PAGE_SIZE until 2 * PAGE_SIZE).toList(), page.data)
        assertEquals(PAGE_SIZE, page.itemsBefore)
        assertEquals(TOTAL - 2 * PAGE_SIZE, page.itemsAfter)
        assertEquals(2 * PAGE_SIZE, page.nextKey)
        assertEquals(0, page.prevKey)
    }

    @Test
    fun `the last page claims no items after it and offers no next key`() = runBlocking {
        val tail = TOTAL - 2 * PAGE_SIZE
        val collection = FakeCollection(TOTAL)
        val source = ScopedPagingSource(collection)

        val page = source.load(PagingSource.LoadParams.Append(key = 2 * PAGE_SIZE, loadSize = PAGE_SIZE, placeholdersEnabled = true))
            as PagingSource.LoadResult.Page

        assertEquals(tail, page.data.size)
        assertEquals(0, page.itemsAfter)
        assertNull(page.nextKey)
    }

    @Test
    fun `a failed load carries the error instead of the length`() = runBlocking {
        val collection = FakeCollection(TOTAL, fail = true)
        val source = ScopedPagingSource(collection)

        val result = source.load(PagingSource.LoadParams.Refresh(key = 0, loadSize = PAGE_SIZE, placeholdersEnabled = true))

        assertTrue(result is PagingSource.LoadResult.Error)
    }

    @Test
    fun `a background refresh invalidates the live source so it re-reads`() = runBlocking {
        val collection = FakeCollection(TOTAL)
        val source = ScopedPagingSource(collection)
        var invalidated = false
        source.registerInvalidatedCallback { invalidated = true }

        // The source starts collecting in a coroutine, so the signal would be
        // dropped if it were emitted before that collector attached.
        collection.awaitCollector()
        collection.change()

        withTimeout(5_000) {
            while (!invalidated) delay(10)
        }
        assertTrue(invalidated)
    }

    private class FakeCollection(
        private val serverTotal: Int,
        private val fail: Boolean = false,
    ) : PagedCollection<Int> {
        private val signals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        override val key = "test"
        override val changes: SharedFlow<Unit> = signals

        override suspend fun total(): Int = serverTotal

        override suspend fun window(offset: Int, size: Int): List<Int> {
            if (fail) throw IOException("offline")
            return (offset until minOf(offset + size, serverTotal)).toList()
        }

        override suspend fun refresh() = Unit

        suspend fun awaitCollector() = withTimeout(5_000) {
            signals.subscriptionCount.first { it > 0 }
        }

        suspend fun change() {
            signals.emit(Unit)
        }
    }

    private companion object {
        const val TOTAL = 120
    }
}
