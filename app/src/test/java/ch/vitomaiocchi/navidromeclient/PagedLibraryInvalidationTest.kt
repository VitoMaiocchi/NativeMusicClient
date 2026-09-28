package ch.vitomaiocchi.navidromeclient

import androidx.paging.testing.ErrorRecovery
import androidx.paging.testing.LoadErrorHandler
import androidx.paging.testing.asSnapshot
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import androidx.paging.PagingData
import ch.vitomaiocchi.navidromeclient.mediaLibrary.MediaRepository
import kotlinx.coroutines.flow.Flow
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Regression test for "An instance of PagingSource was re-used when Pager
 * expected to create a new instance".
 *
 * A cache-first read loads page 0 from Room, then a background revalidation
 * writes new rows. That write invalidates the Room PagingSource, so Pager asks
 * the factory for a *new* generation while the first one is already collected.
 * A factory that hands back a captured instance is rejected on a background
 * dispatcher and kills the process - the launch crash this guards against.
 *
 * The backend is a loopback HTTP stub, so the test is deterministic and does not
 * need a server. It also counts requests: the revalidation must converge rather
 * than spin in a write -> invalidate -> refresh loop.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PagedLibraryInvalidationTest {

    private lateinit var backend: StubBackend

    @Before
    fun startBackend() {
        backend = StubBackend().apply { start() }
    }

    @After
    fun stopBackend() {
        backend.close()
    }

    @Test
    fun `an album page survives the cache invalidation a revalidation causes`() {
        runScenario(
            calls = { backend.albumCalls.get() },
            collect = { repository ->
                repository.getAlbums(SortType.RECENTLY_ADDED, SortOrder.DESCENDING)
            },
            revalidate = { repository ->
                repository.refreshAlbums(SortType.RECENTLY_ADDED, SortOrder.DESCENDING)
            },
        )
    }

    @Test
    fun `an artist page survives the cache invalidation a revalidation causes`() {
        runScenario(
            calls = { backend.artistCalls.get() },
            collect = { repository ->
                repository.getArtists(SortType.RECENTLY_ADDED, SortOrder.DESCENDING)
            },
            revalidate = { repository ->
                repository.refreshArtists(SortType.RECENTLY_ADDED, SortOrder.DESCENDING)
            },
        )
    }

    private fun runScenario(
        calls: () -> Int,
        collect: (MediaRepository) -> Flow<PagingData<*>>,
        revalidate: suspend (MediaRepository) -> Unit,
    ) {
        val repository = MediaRepository(
            RuntimeEnvironment.getApplication(),
            BackendCredentials(backend.baseUrl, "user", "pass"),
        )
        val escaped = AtomicReference<Throwable?>(null)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> escaped.compareAndSet(null, error) }
        try {
            // Seed the cache: the first read has to hit the backend.
            runBlocking {
                withTimeout(30_000) { revalidate(repository) }
            }
            val seededCalls = calls()

            // A revalidation lands *while* the presenter is collecting the cached
            // page. Pager must ask the factory for a fresh generation.
            @Suppress("UNCHECKED_CAST")
            val flow = collect(repository) as Flow<PagingData<Any>>
            val page = runBlocking {
                withTimeout(20_000) {
                    launch(Dispatchers.IO) {
                        delay(500)
                        revalidate(repository)
                    }
                    flow.asSnapshot(LoadErrorHandler { ErrorRecovery.RETURN_CURRENT_SNAPSHOT }) {
                        delay(2_000)
                    }
                }
            }

            // Let any invalidation-triggered generation fail on its own scope.
            val deadline = System.currentTimeMillis() + 3_000
            while (System.currentTimeMillis() < deadline &&
                escaped.get() == null &&
                calls() < 50
            ) {
                Thread.sleep(20)
            }

            assertNull("paging crashed after the cache was invalidated: ${escaped.get()}", escaped.get())
            assertTrue("the cached page was empty", page.isNotEmpty())
            assertTrue("the revalidation never reached the backend", calls() > seededCalls)
            assertTrue(
                "the revalidation spun: ${calls()} requests for a single refresh",
                calls() - seededCalls <= 4,
            )
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        }
    }

    /** A minimal loopback Navidrome-ish backend: `/auth/login` plus paged lists. */
    private class StubBackend {
        private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicReference(true)
        private val total = 120

        val albumCalls = AtomicInteger()
        val artistCalls = AtomicInteger()

        val baseUrl: String = "http://127.0.0.1:${server.localPort}"

        fun start() {
            thread(isDaemon = true, name = "stub-backend") {
                while (running.get()) {
                    val socket = try {
                        server.accept()
                    } catch (e: Exception) {
                        return@thread
                    }
                    try {
                        handle(socket)
                    } catch (_: Exception) {
                    } finally {
                        socket.close()
                    }
                }
            }
        }

        fun close() {
            running.set(false)
            runCatching { server.close() }
        }

        private fun handle(socket: Socket) {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine() ?: return
            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
            }
            repeat(contentLength) { reader.read() }

            val request = requestLine.split(' ')
            val path = request.getOrElse(1) { "/" }
            val query = path.substringAfter('?', "")
            val route = path.substringBefore('?')
            val body: String
            val headers: String
            when (route) {
                "/auth/login" -> {
                    body = """{"token":"stub-token"}"""
                    headers = "Content-Type: application/json"
                }
                "/api/album" -> {
                    albumCalls.incrementAndGet()
                    body = page(query) { """{"id":"a$it","name":"Album $it","artist":"Artist $it"}""" }
                    headers = "Content-Type: application/json\r\nx-total-count: $total"
                }
                "/api/artist" -> {
                    artistCalls.incrementAndGet()
                    body = page(query) { """{"id":"r$it","name":"Artist $it"}""" }
                    headers = "Content-Type: application/json\r\nx-total-count: $total"
                }
                else -> {
                    body = "[]"
                    headers = "Content-Type: application/json"
                }
            }
            write(socket.getOutputStream(), 200, headers, body)
        }

        private fun page(query: String, item: (Int) -> String): String {
            val offset = query.param("_start")
            val end = query.param("_end")
            return (offset until minOf(end, total)).joinToString(",", "[", "]") { item(it) }
        }

        private fun String.param(name: String): Int =
            split('&').firstOrNull { it.startsWith("$name=") }
                ?.substringAfter('=')?.toIntOrNull() ?: 0

        private fun write(out: OutputStream, code: Int, headers: String, body: String) {
            val bytes = body.toByteArray()
            val head = "HTTP/1.1 $code OK\r\n$headers\r\nContent-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            out.write(head.toByteArray())
            out.write(bytes)
            out.flush()
        }
    }
}
