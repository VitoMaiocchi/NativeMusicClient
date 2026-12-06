/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Generates one deterministic gradient cover bitmap per id and size and keeps them in a small bitmap cache.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class DummyCovers {

    private val cache = object : LruCache<String, Bitmap>(CacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val permits = Semaphore(RenderParallelism)
    private val lock = Any()
    private val inFlight = HashMap<String, Request>()

    private class Request(val bitmap: Deferred<Bitmap>) {
        var refs = 0
    }

    fun peek(id: String, size: Int): Bitmap? = cache.get(key(id, size))

    suspend fun cover(id: String, size: Int): Bitmap {
        val pixels = size.coerceIn(MinPixels, MaxPixels)
        val key = key(id, size)
        cache.get(key)?.let { return it }
        val request = synchronized(lock) {
            inFlight[key]?.also { it.refs++ } ?: Request(scope.async { render(key, id, pixels) }).also {
                it.refs = 1
                inFlight[key] = it
            }
        }
        try {
            return request.bitmap.await()
        } finally {
            synchronized(lock) {
                request.refs--
                if (request.refs <= 0) {
                    inFlight.remove(key)
                    request.bitmap.cancel()
                }
            }
        }
    }

    private suspend fun render(key: String, id: String, size: Int): Bitmap = permits.withPermit {
        cache.get(key) ?: draw(id, size).also { cache.put(key, it) }
    }

    private fun draw(id: String, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.setHasAlpha(false)
        val canvas = Canvas(bitmap)
        val hash = id.hashCode()
        val hue = ((hash % 360) + 360) % 360
        val shift = 24 + ((hash ushr 8) % 96)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.62f, 0.30f)),
            Color.HSVToColor(floatArrayOf(((hue + shift) % 360).toFloat(), 0.72f, 0.66f)),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null

        val accent = Color.HSVToColor(floatArrayOf(((hue + 180) % 360).toFloat(), 0.55f, 0.98f))
        paint.color = accent
        paint.alpha = 60

        val cx = ((hash ushr 4) % size).toFloat()
        val cy = ((hash ushr 12) % size).toFloat()
        val radius = size * (0.24f + ((hash ushr 20) % 24) / 100f)
        canvas.drawCircle(cx, cy, radius, paint)
        paint.alpha = 110
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.02f
        repeat(3) { ring ->
            canvas.drawCircle(cx, cy, radius * (1.35f + ring * 0.28f), paint)
        }
        paint.style = Paint.Style.FILL

        paint.color = Color.HSVToColor(floatArrayOf(((hue + 90) % 360).toFloat(), 0.35f, 0.95f))
        paint.alpha = 40
        val band = size * 0.10f
        repeat(4) { stripe ->
            val y = size * 0.12f + stripe * band * 1.9f
            canvas.drawRect(0f, y, size.toFloat(), y + band, paint)
        }

        paint.color = accent
        paint.alpha = 230
        canvas.drawCircle(size * 0.5f, size * 0.5f, size * 0.035f, paint)
        paint.alpha = 150
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.012f
        canvas.drawCircle(size * 0.5f, size * 0.5f, size * 0.16f, paint)
        paint.style = Paint.Style.FILL

        return bitmap
    }

    private fun key(id: String, size: Int): String = "$id@${size.coerceIn(MinPixels, MaxPixels)}"

    private companion object {
        const val MinPixels = 64

        const val MaxPixels = 512

        const val RenderParallelism = 3

        const val CacheBytes = 24 * 1024 * 1024
    }
}
