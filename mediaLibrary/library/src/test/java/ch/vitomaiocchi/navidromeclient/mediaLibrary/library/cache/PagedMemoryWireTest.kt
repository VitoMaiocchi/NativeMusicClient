package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wire half of a paginated cache: which page is asked for, how many times, and
 * how a whole-list detail answer is spread over the pages it covers.
 *
 * A page is fetched while the wire has not confirmed it; once confirmed, or once
 * the wire said it has nothing, it is never asked again. A detail call answers for
 * the whole request rather than one page, so its rows are split across every page
 * they cover and written through as one list.
 */
class PagedMemoryWireTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `a page the wire confirmed is never asked again`() = runBlocking {
        val remoteCalls = AtomicInteger()
        val memory = memory(
            localPage = { offset, size -> ids(offset, size) },
            remotePage = { offset, size ->
                remoteCalls.incrementAndGet()
                RemotePage(ids(offset, size), 200)
            },
        )

        assertEquals((0 until 10).toList(), memory.read(0, 10))
        assertEquals(1, remoteCalls.get())

        memory.read(0, 10)
        memory.read(5, 5)

        assertEquals("a wire-confirmed page must not be re-fetched", 1, remoteCalls.get())
    }

    @Test
    fun `a detail answer is split across every page it covers and asked for once`() = runBlocking {
        val offsets = Collections.synchronizedList(ArrayList<Int>())
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, _ ->
                offsets += offset
                if (offset == 0) RemotePage((0 until 120).map { "d$it" }, 120) else null
            },
        )

        assertEquals((0 until 120).map { "d$it" }, memory.read(0, 120))
        assertEquals("only the offset the detail was asked at reaches the wire", listOf(0), offsets)

        // Pages one and two were filled by the split and are wire-confirmed.
        assertEquals((50 until 110).map { "d$it" }, memory.read(50, 60))
        assertEquals(listOf(0), offsets)
    }

    @Test
    fun `a detail answer is written through as one whole list`() = runBlocking {
        val stored = AtomicReference<List<String>>()
        val stores = AtomicInteger()
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, _ ->
                if (offset == 0) RemotePage((0 until 120).map { "d$it" }, 120) else null
            },
            storeLocal = { stores.incrementAndGet(); stored.set(it) },
        )

        memory.read(0, 120)

        assertEquals("a split detail reaches the store once, not once per page", 1, stores.get())
        assertEquals("the store sees the whole list, not the first page", (0 until 120).map { "d$it" }, stored.get())
    }

    @Test
    fun `a paged source answers each offset and each page is written through`() = runBlocking {
        val offsets = Collections.synchronizedList(ArrayList<Int>())
        val stores = AtomicInteger()
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, size ->
                offsets += offset
                RemotePage(ids(offset, size), 200)
            },
            storeLocal = { stores.incrementAndGet() },
        )

        assertEquals((0 until 120).toList(), memory.read(0, 120))

        assertEquals(listOf(0, PAGE_SIZE, 2 * PAGE_SIZE), offsets)
        assertEquals("each page is its own write", 3, stores.get())
    }

    @Test
    fun `a page the wire has no answer for is not asked again`() = runBlocking {
        val secondPageCalls = AtomicInteger()
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, size ->
                if (offset == 0) RemotePage(ids(offset, size), 200)
                else {
                    secondPageCalls.incrementAndGet()
                    null
                }
            },
        )

        memory.read(0, 1)
        assertTrue(memory.read(PAGE_SIZE, 1).isEmpty())
        assertEquals(1, secondPageCalls.get())

        memory.read(PAGE_SIZE, 1)

        assertEquals("the wire has no answer for that page, so it is not asked again", 1, secondPageCalls.get())
    }

    @Test
    fun `an offline page is not retried while a different page is still tried once`() = runBlocking {
        val calls = Collections.synchronizedList(ArrayList<Int>())
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, size ->
                calls += offset
                if (offset == PAGE_SIZE) throw IOException("offline") else RemotePage(ids(offset, size), 200)
            },
        )

        memory.read(0, 1)
        assertTrue(memory.read(PAGE_SIZE, 1).isEmpty())
        memory.read(PAGE_SIZE, 1)
        assertEquals("a failed page is not hammered", 1, calls.count { it == PAGE_SIZE })

        // A page never seen before is still worth one attempt.
        memory.read(2 * PAGE_SIZE, 1)
        assertEquals(1, calls.count { it == 2 * PAGE_SIZE })
    }

    @Test
    fun `a detail that grew below the first page is seen by a refresh`() = runBlocking {
        val rows = AtomicReference((0 until 60).map { "d$it" })
        val stores = AtomicInteger()
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, _ ->
                if (offset == 0) RemotePage(rows.get(), rows.get().size) else null
            },
            storeLocal = { stores.incrementAndGet() },
        )

        assertEquals((0 until 60).map { "d$it" }, memory.read(0, 60))
        val versionBefore = memory.version.value
        val storesBefore = stores.get()

        // A row appears past the first page; the head page is unchanged.
        rows.set((0 until 61).map { "d$it" })
        memory.refresh()

        assertEquals(61, memory.total())
        assertTrue("a detail that grew must re-emit", memory.version.value > versionBefore)
        assertEquals("the grown detail must reach disk once", storesBefore + 1, stores.get())
        assertEquals((0 until 61).map { "d$it" }, memory.read(0, 61))
    }

    @Test
    fun `a detail that shrank below a page is seen by a refresh`() = runBlocking {
        val rows = AtomicReference((0 until 60).map { "d$it" })
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, _ ->
                if (offset == 0) RemotePage(rows.get(), rows.get().size) else null
            },
        )

        memory.read(0, 60)
        rows.set((0 until 10).map { "d$it" })
        memory.refresh()

        assertEquals(10, memory.total())
        assertEquals((0 until 10).map { "d$it" }, memory.read(0, 10))
    }

    @Test
    fun `an offline refresh keeps every page and never throws`() = runBlocking {
        var online = true
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, size ->
                if (!online) throw IOException("offline")
                RemotePage(ids(offset, size), 120)
            },
        )

        assertEquals((0 until 120).toList(), memory.read(0, 120))
        val version = memory.version.value

        online = false
        memory.refresh() // must not throw

        assertEquals("an unanswered refresh must not re-emit", version, memory.version.value)
        assertEquals("an unanswered refresh must keep the pages it holds", (0 until 120).toList(), memory.read(0, 120))
    }

    @Test
    fun `a row renamed below the first page is seen and written by a refresh`() = runBlocking {
        val rows = AtomicReference((0 until 120).map { "d$it" })
        val stored = AtomicReference<List<String>>()
        val stores = AtomicInteger()
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, _ ->
                if (offset == 0) RemotePage(rows.get(), rows.get().size) else null
            },
            storeLocal = { stores.incrementAndGet(); stored.set(it) },
            detail = true,
        )

        // Only the head page is read; page one stays unconfirmed.
        assertEquals((0 until 10).map { "d$it" }, memory.read(0, 10))
        val version = memory.version.value
        val storesBefore = stores.get()

        rows.set((0 until 120).map { if (it == 60) "renamed" else "d$it" })
        memory.refresh()

        assertTrue("a change below the head must re-emit", memory.version.value > version)
        assertEquals("the refresh writes the detail exactly once", storesBefore + 1, stores.get())
        assertEquals((0 until 120).map { if (it == 60) "renamed" else "d$it" }, stored.get())
    }

    @Test
    fun `a read is clamped to the total the server reported`() = runBlocking {
        val memory = memory(
            localPage = { _, _ -> emptyList() },
            remotePage = { _, _ -> RemotePage((0 until 3).toList(), 3) },
        )

        assertEquals((0 until 3).toList(), memory.read(0, 100))
        assertTrue(memory.read(3, 10).isEmpty())
    }

    private fun ids(offset: Int, size: Int): List<Int> = (offset until offset + size).toList()

    private fun <T : Any> memory(
        localPage: suspend (offset: Int, size: Int) -> List<T>,
        remotePage: suspend (offset: Int, size: Int) -> RemotePage<T>?,
        storeLocal: suspend (List<T>) -> Unit = {},
        detail: Boolean = false,
    ): PagedMemory<T> = PagedMemory(
        key = "wire",
        scope = scope,
        localPage = localPage,
        localSize = { 0 },
        remotePage = remotePage,
        storeLocal = storeLocal,
        detail = detail,
    )
}
