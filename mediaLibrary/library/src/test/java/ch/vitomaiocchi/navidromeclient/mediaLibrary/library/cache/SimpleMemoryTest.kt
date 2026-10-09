package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The whole-list cache answers with what it holds, and a refresh that finds the
 * value unchanged neither writes it back nor disturbs the reader.
 */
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
        delay(50) // let the wire half land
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
}
