/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Generates one deterministic gradient cover bitmap per id and keeps them in a small bitmap cache.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.LruCache

internal class DummyCovers {

    private val cache = object : LruCache<String, Bitmap>(CacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun peek(id: String): Bitmap? = cache.get(id)

    fun cover(id: String): Bitmap = cache.get(id) ?: render(id).also { cache.put(id, it) }

    private fun render(id: String): Bitmap {
        val size = CoverSize
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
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

    private companion object {
        const val CoverSize = 256

        const val CacheBytes = 24 * 1024 * 1024
    }
}
