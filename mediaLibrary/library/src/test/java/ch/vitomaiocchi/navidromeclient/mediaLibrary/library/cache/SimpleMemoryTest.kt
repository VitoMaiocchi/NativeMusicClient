/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests the whole-list cache: local answers, unchanged refreshes and stable readers.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.awaitUntil
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimpleMemoryTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `a refresh that finds the same rows writes nothing`() = runBlocking {
        val stores = AtomicInteger()
        val memory = SimpleMemory(scope, local = { listOf("a") }, remote = { listOf("a") }) {
            stores.incrementAndGet()
        }

        assertEquals(listOf("a"), memory.flow().first())
        delay(50)
        val afterFill = stores.get()

        memory.refresh()

        assertEquals("an unchanged refresh must not write back", afterFill, stores.get())
        assertEquals(listOf("a"), memory.flow().first())
    }

    @Test
    fun `a refresh that finds other rows replaces them and writes through`() = runBlocking {
        val stores = AtomicInteger()
        var remoteRows = listOf("a")
        val memory = SimpleMemory(scope, local = { listOf("a") }, remote = { remoteRows }) {
            stores.incrementAndGet()
        }

        assertEquals(listOf("a"), memory.flow().first())
        delay(50)

        remoteRows = listOf("b")
        memory.refresh()

        assertEquals(listOf("b"), memory.flow().first())
        assertEquals("the new rows must be written through", 1, stores.get())
    }

    @Test
    fun `a refresh the server cannot answer is a non-event and keeps the value`() = runBlocking {
        val memory = SimpleMemory(
            scope,
            local = { listOf("a") },
            remote = { throw IOException("offline") },
        ) {}

        assertEquals(listOf("a"), memory.flow().first())
        delay(50)

        memory.refresh()

        assertEquals(listOf("a"), memory.flow().first())
    }

    @Test
    fun `a refresh the server answered runs the side call even when the value stands`() = runBlocking {
        val onRemoteCalls = AtomicInteger()
        val memory = SimpleMemory(
            scope,
            local = { listOf("a") },
            remote = { listOf("a") },
            onRemote = { onRemoteCalls.incrementAndGet() },
        ) {}

        assertEquals(listOf("a"), memory.flow().first())
        delay(50)
        val afterFill = onRemoteCalls.get()

        memory.refresh()

        assertEquals("the wire answered, so the detail must reach disk", afterFill + 1, onRemoteCalls.get())
    }

    @Test
    fun `a refresh the server cannot answer does not run the side call`() = runBlocking {
        val onRemoteCalls = AtomicInteger()
        val memory = SimpleMemory(
            scope,
            local = { listOf("a") },
            remote = { throw IOException("offline") },
            onRemote = { onRemoteCalls.incrementAndGet() },
        ) {}

        memory.refresh()

        assertEquals("an unanswered call carries no detail to store", 0, onRemoteCalls.get())
    }

    @Test
    fun `a fill whose wire answer differs replaces the disk rows and writes them through`() = runBlocking {
        val stored = AtomicInteger()
        val memory = SimpleMemory(
            scope,
            local = { listOf("a") },
            remote = { delay(100); listOf("b") },
        ) { stored.incrementAndGet() }

        assertEquals("the disk answer is handed back first", listOf("a"), memory.flow().first())
        delay(200)
        assertEquals(listOf("b"), memory.flow().first())
        assertEquals("the server's rows must be written through", 1, stored.get())
        assertEquals("the disk rows must not be written back", 1, stored.get())
    }

    @Test
    fun `a fill the wire cannot answer keeps the disk rows`() = runBlocking {
        val memory = SimpleMemory(
            scope,
            local = { listOf("a") },
            remote = { throw IOException("offline") },
        ) {}

        assertEquals(listOf("a"), memory.flow().first())
        delay(50)
        assertEquals(listOf("a"), memory.flow().first())
    }

    @Test
    fun `a fill the disk cannot answer still lands the server's rows`() = runBlocking {
        val memory = SimpleMemory(
            scope,
            local = { throw IOException("no db") },
            remote = { listOf("b") },
        ) {}

        delay(50)
        assertEquals(listOf("b"), memory.flow().first())
    }

    @Test
    fun `a fill overtaken by a refresh cannot overwrite the newer rows`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val stores = Collections.synchronizedList(mutableListOf<List<String>>())
        var remoteRows = listOf("old")
        val memory = SimpleMemory(
            scope,
            local = { emptyList() },
            remote = {
                val rows = remoteRows
                if (rows == listOf("old")) gate.await()
                rows
            },
        ) { stores += it }

        val filling = launch { memory.flow().first() }
        delay(100)
        remoteRows = listOf("new")
        memory.refresh()
        gate.complete(Unit)
        filling.join()

        assertEquals(listOf("new"), memory.flow().first())
        assertTrue(
            "the overtaken fill must not write its rows through",
            stores.none { it == listOf("old") },
        )
    }

    @Test
    fun `a fill that could not reach the wire is retried by a later read`() = runBlocking {
        var online = false
        val calls = AtomicInteger()
        val memory = SimpleMemory(
            scope,
            local = { emptyList() },
            remote = {
                calls.incrementAndGet()
                if (online) listOf("b") else throw IOException("offline")
            },
        ) {}

        assertEquals(emptyList<String>(), memory.flow().first())
        delay(50)
        assertNull(memory.wire())

        online = true

        assertEquals(listOf("b"), memory.wire())
        assertEquals(listOf("b"), memory.wire())
        assertEquals(3, calls.get())
    }
}
