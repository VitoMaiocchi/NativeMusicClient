/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests how a paged cache combines disk and wire answers for the same page.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.RemotePage
import java.io.IOException
import java.util.Collections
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
        assertEquals((0 until PAGE_SIZE).map { "fresh-$it" }, stored.get())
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

        assertTrue(memory.read(PAGE_SIZE, 1).isEmpty())
        assertEquals(1, remoteCalls.get())
        assertTrue(memory.read(PAGE_SIZE + 1, 1).isEmpty())
        assertEquals("a page already known unreachable must not be asked again", 1, remoteCalls.get())
    }

    @Test
    fun `a refresh that finds a changed head replaces it and re-emits`() = runBlocking {
        val generation = AtomicInteger()
        val remoteCalls = AtomicInteger()
        val memory = memory(
            key = "refresh",
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, size ->
                remoteCalls.incrementAndGet()
                RemotePage((offset until offset + size).map { "r${generation.get()}-$it" }, 120)
            },
        )

        val before = memory.version.value
        assertEquals((0 until 10).map { "r0-$it" }, memory.read(0, 10))
        assertEquals(120, memory.total())

        generation.set(1)
        memory.refresh()

        assertEquals("the head is re-read", 2, remoteCalls.get())
        assertEquals(120, memory.total())
        assertEquals((0 until 10).map { "r1-$it" }, memory.read(0, 10))
        assertEquals("the refreshed head is served from memory", 2, remoteCalls.get())
        assertTrue("the refresh did not advance the version", memory.version.value > before)
    }

    @Test
    fun `a refresh that finds the same head keeps the pages and writes nothing`() = runBlocking {
        val remoteCalls = AtomicInteger()
        val stores = AtomicInteger()
        val memory = memory(
            key = "unchanged",
            localPage = { offset, size -> ids(offset, size) },
            remotePage = { offset, size ->
                remoteCalls.incrementAndGet()
                RemotePage(ids(offset, size), 2 * PAGE_SIZE)
            },
            storeLocal = { stores.incrementAndGet() },
        )

        memory.read(0, 1)
        memory.read(PAGE_SIZE, 1)
        assertEquals("two pages read", 2, remoteCalls.get())
        val version = memory.version.value

        memory.refresh()

        assertEquals("the head is re-read", 3, remoteCalls.get())
        assertEquals("an unchanged head must not be written back", 0, stores.get())
        assertEquals("an unchanged head must not re-emit", version, memory.version.value)
        memory.read(PAGE_SIZE, 1)
        assertEquals("the page below the head survived the refresh", 3, remoteCalls.get())
    }

    @Test
    fun `a refresh that comes back without a total keeps the one it knew`() = runBlocking {
        val calls = AtomicInteger()
        val memory = memory(
            key = "total",
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, size ->
                RemotePage(ids(offset, size), if (calls.incrementAndGet() == 1) 100 else null)
            },
        )

        memory.read(0, 10)
        assertEquals(100, memory.total())

        memory.refresh()

        assertEquals("a total-less refresh must not erase the total", 100, memory.total())
    }

    @Test
    fun `an empty page left by a failed read is retired by a refresh that finds the same head`() = runBlocking {
        var online = true
        val pageOneCalls = AtomicInteger()
        val memory = memory(
            key = "recover",
            localPage = { _, _ -> emptyList() },
            remotePage = { offset, size ->
                if (offset == PAGE_SIZE) pageOneCalls.incrementAndGet()
                if (!online) throw IOException("offline")
                RemotePage(ids(offset, size), 2 * PAGE_SIZE)
            },
        )

        memory.read(0, 1)
        online = false
        assertTrue(memory.read(PAGE_SIZE, 1).isEmpty())
        assertEquals("the page is asked once", 1, pageOneCalls.get())
        assertTrue(memory.read(PAGE_SIZE, 1).isEmpty())
        assertEquals("a page that failed must not be asked again while it stays down", 1, pageOneCalls.get())

        online = true
        memory.refresh()

        assertEquals(listOf(PAGE_SIZE), memory.read(PAGE_SIZE, 1))
        assertEquals("the empty page must be retired once the server answers", 2, pageOneCalls.get())
    }

    @Test
    fun `a refresh that learns a larger wire total after the disk filled the head re-emits`() = runBlocking {
        val memory = PagedMemory(
            key = "advertised-total",
            scope = scope,
            localPage = { offset, size -> ids(offset, size) },
            localSize = { PAGE_SIZE },
            remotePage = { offset, size -> RemotePage(ids(offset, size), PAGE_SIZE * 4) },
            storeLocal = {},
        )

        val version = memory.version.value
        assertEquals(PAGE_SIZE, memory.total())
        assertEquals((0 until PAGE_SIZE).toList(), memory.read(0, PAGE_SIZE))

        memory.refresh()

        assertTrue("a larger wire total must reach the reader", memory.version.value > version)
    }

    @Test
    fun `a page fill overtaken by a refresh cannot cache its stale rows`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val stores = Collections.synchronizedList(mutableListOf<List<String>>())
        var refreshed = false
        val memory = PagedMemory(
            key = "stale-fill",
            scope = scope,
            localPage = { _, _ -> emptyList() },
            localSize = { 0 },
            remotePage = { offset, size ->
                when {
                    offset == 0 && refreshed -> RemotePage((0 until size).map { "new-$it" }, 2 * PAGE_SIZE)
                    offset == 0 -> RemotePage((0 until size).map { "head-$it" }, 2 * PAGE_SIZE)
                    else -> {
                        gate.await()
                        RemotePage((offset until offset + size).map { "stale-$it" }, 2 * PAGE_SIZE)
                    }
                }
            },
            storeLocal = { stores += it },
        )

        assertEquals(listOf("head-0"), memory.read(0, 1))

        val slow = launch { memory.read(PAGE_SIZE, 1) }
        delay(100)
        refreshed = true
        memory.refresh()
        gate.complete(Unit)
        slow.join()

        assertTrue(
            "a page filled for the old list must not reach the disk",
            stores.none { page -> page.any { it.startsWith("stale-") } },
        )
        assertEquals(listOf("stale-$PAGE_SIZE"), memory.read(PAGE_SIZE, 1))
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
