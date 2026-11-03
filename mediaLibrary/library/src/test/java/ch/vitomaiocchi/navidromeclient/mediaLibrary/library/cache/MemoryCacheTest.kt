/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that the memory cache registry reuses one instance per request and drops the least recently used requests.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class MemoryCacheTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val cache = MemoryCache(scope, maxEntries = 2)

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun paged(key: String): PagedMemory<Int> = cache.paged(
        key,
        localPage = { _, _ -> emptyList() },
        localSize = { 0 },
        remotePage = { _, _ -> null },
        storeLocal = {},
    )

    @Test
    fun `the same request gets the same cache instance`() {
        assertSame(paged("a"), paged("a"))
    }

    @Test
    fun `only the least recently used requests are dropped`() {
        val first = paged("a")
        val second = paged("b")

        assertSame(first, paged("a"))

        paged("c")

        assertSame(first, paged("a"))
        assertNotSame(second, paged("b"))
    }
}
