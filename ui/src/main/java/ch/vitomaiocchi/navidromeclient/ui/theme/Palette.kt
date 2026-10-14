package ch.vitomaiocchi.navidromeclient.ui.theme

/**
 * The colours a piece of cover art lends to the ui, in the spirit of the Flutter
 * side's `palette_generator`: one loud "vibrant" swatch and one quiet "muted"
 * one, each also offered light and dark, so the player can tint the swipe
 * reveal, the progress bar and the seek bar to whatever is playing. A null means
 * the art had nothing to give and the caller falls back.
 */
internal data class Palette(
    val vibrant: Int? = null,
    val lightVibrant: Int? = null,
    val darkVibrant: Int? = null,
    val muted: Int? = null,
    val lightMuted: Int? = null,
    val darkMuted: Int? = null,
    val dominant: Int? = null,
)

/** Below this saturation a colour counts as muted rather than vibrant. */
private const val VibrantSaturation = 0.30f

/** Below this brightness there is nothing left to tint with. */
private const val DarkestVibrant = 0.25f

private const val HueBins = 12

/** Hue bin, then muted-or-not, then lightness: six buckets per hue bin. */
private const val Buckets = HueBins * 6

/**
 * One pass over the pixels, bucketed by hue, whether they are vibrant at all and
 * how light they are. Vibrant swatches are ranked by how colourful they are,
 * muted ones by how much of the art they cover, and the dominant one is simply
 * the busiest bucket.
 */
internal fun paletteOf(pixels: IntArray): Palette {
    val counts = IntArray(Buckets)
    val reds = LongArray(Buckets)
    val greens = LongArray(Buckets)
    val blues = LongArray(Buckets)
    val saturations = FloatArray(Buckets)
    val values = FloatArray(Buckets)

    for (pixel in pixels) {
        if (pixel ushr 24 < 128) continue

        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val saturation = if (max == 0) 0f else (max - min) / max.toFloat()
        val value = max / 255f

        val index = bucketOf(hueOf(r, g, b, max, min), saturation, value)
        counts[index]++
        reds[index] += r
        greens[index] += g
        blues[index] += b
        saturations[index] += saturation
        values[index] += value
    }

    val swatch = { index: Int -> swatchAt(index, counts, reds, greens, blues) }
    // Saturation is what makes a colour loud, so a fully saturated one counts
    // however bright it is; only the near black ones have nothing to give.
    val vibrant: (Int) -> Boolean = { i ->
        counts[i] > 0 &&
            average(saturations, counts, i) >= VibrantSaturation &&
            average(values, counts, i) >= DarkestVibrant
    }
    val muted: (Int) -> Boolean = { i -> counts[i] > 0 && average(saturations, counts, i) < VibrantSaturation }

    return Palette(
        vibrant = pick(counts, saturations, vibrant, byColour = true)?.let(swatch),
        lightVibrant = pick(counts, saturations, { vibrant(it) && it % 3 == 2 }, byColour = true)?.let(swatch),
        darkVibrant = pick(counts, saturations, { vibrant(it) && it % 3 == 0 }, byColour = true)?.let(swatch),
        muted = pick(counts, saturations, muted, byColour = false)?.let(swatch),
        lightMuted = pick(counts, saturations, { muted(it) && it % 3 == 2 }, byColour = false)?.let(swatch),
        darkMuted = pick(counts, saturations, { muted(it) && it % 3 == 0 }, byColour = false)?.let(swatch),
        dominant = pick(counts, saturations, { counts[it] > 0 }, byColour = false)?.let(swatch),
    )
}

private fun bucketOf(hue: Float, saturation: Float, value: Float): Int {
    val hueBin = (hue / (360f / HueBins)).toInt().coerceIn(0, HueBins - 1)
    val muted = if (saturation < VibrantSaturation) 1 else 0
    val lightness = when {
        value < 0.45f -> 0
        value >= 0.75f -> 2
        else -> 1
    }
    return hueBin * 6 + muted * 3 + lightness
}

/** The bucket that best represents a group, or null if none of them holds any pixel. */
private fun pick(
    counts: IntArray,
    saturations: FloatArray,
    qualifies: (Int) -> Boolean,
    byColour: Boolean,
): Int? {
    var best: Int? = null
    var bestScore = 0f
    for (i in counts.indices) {
        if (!qualifies(i)) continue
        val score = counts[i] * (if (byColour) average(saturations, counts, i) else 1f)
        if (score > bestScore) {
            bestScore = score
            best = i
        }
    }
    return best
}

/** The average of the colours in a bucket, as opaque argb. */
private fun swatchAt(index: Int, counts: IntArray, reds: LongArray, greens: LongArray, blues: LongArray): Int {
    val count = counts[index]
    return (0xFF shl 24) or
        ((reds[index] / count).toInt() shl 16) or
        ((greens[index] / count).toInt() shl 8) or
        (blues[index] / count).toInt()
}

private fun average(sums: FloatArray, counts: IntArray, index: Int): Float = sums[index] / counts[index]

private fun hueOf(r: Int, g: Int, b: Int, max: Int, min: Int): Float {
    val span = (max - min).toFloat()
    if (span == 0f) return 0f
    val hue = when (max) {
        r -> 60f * (((g - b) / span) % 6f)
        g -> 60f * ((b - r) / span + 2f)
        else -> 60f * ((r - g) / span + 4f)
    }
    return if (hue < 0f) hue + 360f else hue
}
