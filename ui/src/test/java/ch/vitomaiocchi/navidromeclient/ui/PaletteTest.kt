package ch.vitomaiocchi.navidromeclient.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ch.vitomaiocchi.navidromeclient.ui.theme.paletteOf

/**
 * The palette is pure arithmetic over pixels, so it is tested without a device:
 * what matters is that a colour lands in the bucket it belongs in and that the
 * swatch handed back is the colour that was fed in.
 */
class PaletteTest {

    @Test
    fun `no pixels leaves every swatch empty`() {
        val palette = paletteOf(IntArray(0))

        assertNull(palette.vibrant)
        assertNull(palette.muted)
        assertNull(palette.dominant)
    }

    @Test
    fun `fully transparent pixels are ignored`() {
        // The same red, but with no alpha behind it.
        val palette = paletteOf(IntArray(64) { 0x00FF0000 })

        assertNull(palette.vibrant)
        assertNull(palette.dominant)
    }

    @Test
    fun `a bright red cover gives a bright vibrant red`() {
        val palette = paletteOf(IntArray(64) { 0xFFFF0000.toInt() })

        assertEquals(0xFFFF0000.toInt(), palette.vibrant)
        assertEquals(0xFFFF0000.toInt(), palette.lightVibrant)
        assertNull(palette.darkVibrant)
        assertEquals(0xFFFF0000.toInt(), palette.dominant)
    }

    @Test
    fun `a dark red cover gives a dark vibrant red`() {
        // 0x66 is under the light threshold, so this bucket is the dark one.
        val palette = paletteOf(IntArray(64) { 0xFF661100.toInt() })

        assertEquals(0xFF661100.toInt(), palette.vibrant)
        assertEquals(0xFF661100.toInt(), palette.darkVibrant)
        assertNull(palette.lightVibrant)
    }

    @Test
    fun `grey is muted and is not vibrant`() {
        val palette = paletteOf(IntArray(64) { 0xFF808080.toInt() })

        assertEquals(0xFF808080.toInt(), palette.muted)
        assertEquals(0xFF808080.toInt(), palette.dominant)
        assertNull(palette.vibrant)
    }

    @Test
    fun `a grey cover with a blue corner keeps the grey and finds the blue`() {
        val pixels = IntArray(100) { 0xFF808080.toInt() } + IntArray(2) { 0xFF0000FF.toInt() }

        val palette = paletteOf(pixels)

        // The grey covers almost everything, so it wins the dominant and muted
        // swatches, while the one loud colour is still found as the vibrant one.
        assertEquals(0xFF808080.toInt(), palette.dominant)
        assertEquals(0xFF808080.toInt(), palette.muted)
        assertEquals(0xFF0000FF.toInt(), palette.vibrant)
    }

    @Test
    fun `a swatch is opaque even when its pixels were not`() {
        val palette = paletteOf(IntArray(16) { 0x80FF0000.toInt() })

        assertEquals(0xFF000000.toInt(), palette.dominant?.and(0xFF000000.toInt()))
    }
}
