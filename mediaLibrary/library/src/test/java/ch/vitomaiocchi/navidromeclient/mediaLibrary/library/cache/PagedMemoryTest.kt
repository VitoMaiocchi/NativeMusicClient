package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cache of a paginated request is filled from disk and from the wire at the
 * same time. Disk answers fill an empty page and are never overwritten by an
 * identical server page; a differing server page wins and is written through. A
 * page is dispatched once, and a failed wire page falls back to disk.
 */
class PagedMemoryTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `disk fills the page, an identical server page is not written back, total comes from the wire`() =
        runBlocking {
            val localCalls = AtomicInteger()
            val remoteCalls = AtomicInteger()
            val stores = AtomicInteger()
            val memory = memory(
                key = "agree",
                localPage = { offset, size -> localCalls.incrementAndGet(); ids(offset, size) },
                remotePage = { offset, size -> remoteCalls.incrementAndGet(); RemotePage(ids(offset, size), 100) },
                storeLocal = { stores.incrementAndGet() },
            )

            assertEquals((0..9).toList(), memory.read(0, 10))
            assertEquals(1, localCalls.get())
            assertEquals(1, remoteCalls.get())
            assertEquals("an identical server page must not be written back", 0, stores.get())
            assertEquals(100, memory.total())
        }

    @Test
    fun `a differing server page replaces the disk page and is written through`() = runBlocking {
        val stored = AtomicReference<List<String>>()
        val stores = AtomicInteger()
        val memory = memory(
            key = "differ",
            localPage = { offset, size -> (offset until offset + size).map { "stale-$it" } },
            remotePage = { offset, size ->
                RemotePage((offset until offset + size).map { "fresh-$it" }, 50)
            },
            storeLocal = { stores.incrementAndGet(); stored.set(it) },
        )

        assertEquals((0 until 5).map { "fresh-$it" }, memory.read(0, 5))
        assertEquals(1, stores.get())
        assertEquals((0 until 50).map { "fresh-$it" }, stored.get())
    }

    @Test
    fun `two readers of the same page share one dispatch`() = runBlocking {
        val localGate = CompletableDeferred<Unit>()
        val remoteGate = CompletableDeferred<Unit>()
        val remoteCalls = AtomicInteger()
        val memory = memory(
            key = "shared",
            localPage = { _, _ -> localGate.await(); emptyList() },
            remotePage = { _, size ->
                remoteCalls.incrementAndGet()
                remoteGate.await()
                RemotePage(List(size) { it }, null)
            },
        )

        val first = launch { memory.read(0, 1) }
        delay(100)
        val second = launch { memory.read(0, 1) }
        delay(150)
        assertEquals("the second reader dispatched its own request", 1, remoteCalls.get())

        localGate.complete(Unit)
        remoteGate.complete(Unit)
        first.join()
        second.join()
        assertEquals(1, remoteCalls.get())
    }

    @Test
    fun `a page the wire cannot answer falls back to disk and is not retried`() = runBlocking {
        val remoteCalls = AtomicInteger()
        val memory = memory(
            key = "offline",
            localPage = { offset, size -> if (offset == 0) ids(offset, size) else emptyList() },
            remotePage = { _, _ ->
                remoteCalls.incrementAndGet()
                throw IOException("offline")
            },
        )

        assertTrue(memory.read(60, 1).isEmpty())
        assertEquals(1, remoteCalls.get())
        assertTrue(memory.read(61, 1).isEmpty())
        assertEquals("a page already known unreachable must not be asked again", 1, remoteCalls.get())
    }

    @Test
    fun `a refresh drops the pages and re-reads the head`() = runBlocking {
        val remoteCalls = AtomicInteger()
        val memory = memory(
            key = "refresh",
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, size ->
                remoteCalls.incrementAndGet()
                RemotePage((offset until offset + size).map { "r$it" }, 120)
            },
        )

        val before = memory.version.value
        assertEquals((0 until 10).map { "r$it" }, memory.read(0, 10))
        assertEquals(120, memory.total())

        memory.refresh()

        assertEquals("the head is re-read", 2, remoteCalls.get())
        assertEquals(120, memory.total())
        assertEquals((0 until 10).map { "r$it" }, memory.read(0, 10))
        assertEquals("the refreshed head is served from memory", 2, remoteCalls.get())
        assertTrue("the refresh did not advance the version", memory.version.value > before)
        delay(150)
    }

    private fun ids(offset: Int, size: Int): List<Int> = (offset until offset + size).toList()

    private fun <T : Any> memory(
        key: String,
        localPage: suspend (offset: Int, size: Int) -> List<T>,
        remotePage: suspend (offset: Int, size: Int) -> RemotePage<T>,
        storeLocal: suspend (List<T>) -> Unit = {},
    ): PagedMemory<T> = PagedMemory(
        key = key,
        scope = scope,
        localPage = localPage,
        localSize = { 0 },
        remotePage = remotePage,
        storeLocal = storeLocal,
    )
}
