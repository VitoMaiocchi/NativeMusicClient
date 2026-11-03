/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests the short-lived snapshot holder that keeps deep starred pages from refetching the whole starred list.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshingValueTest {

    private class Source {
        var calls = 0
        var value = "first"

        suspend fun fetch(): String {
            calls++
            return value
        }
    }

    @Test
    fun `a fresh snapshot is reused until it is invalidated`() = runBlocking {
        val source = Source()
        val cache = RefreshingValue<String>(60_000)

        assertEquals("first", cache.get(refresh = false) { source.fetch() })
        source.value = "second"
        assertEquals("first", cache.get(refresh = false) { source.fetch() })
        assertEquals(1, source.calls)

        cache.invalidate()
        assertEquals("second", cache.get(refresh = false) { source.fetch() })
        assertEquals(2, source.calls)
    }

    @Test
    fun `a refreshing read always goes back to the source`() = runBlocking {
        val source = Source()
        val cache = RefreshingValue<String>(60_000)

        cache.get(refresh = true) { source.fetch() }
        source.value = "second"
        assertEquals("second", cache.get(refresh = true) { source.fetch() })
        assertEquals(2, source.calls)
        assertEquals("second", cache.get(refresh = false) { source.fetch() })
        assertEquals(2, source.calls)
    }

    @Test
    fun `a snapshot older than the ttl is fetched again`() = runBlocking {
        val source = Source()
        val cache = RefreshingValue<String>(0)

        cache.get(refresh = false) { source.fetch() }
        cache.get(refresh = false) { source.fetch() }

        assertEquals(2, source.calls)
    }
}
