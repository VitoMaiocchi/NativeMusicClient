package ch.vitomaiocchi.navidromeclient.dummy

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stand-in sound, checked as numbers because the JVM has nowhere to play it. */
class ToneTest {

    private val track = DummyData.tracks.first()
    private val other = DummyData.tracks[1]

    @Test
    fun `one second of mono at the sample rate`() {
        assertEquals(Tone.SampleRate, Tone.samples(track).size)
    }

    @Test
    fun `fades in and out so the loop does not click`() {
        val samples = Tone.samples(track)

        assertEquals("first sample", 0, samples.first().toInt())
        assertEquals("last sample", 0, samples.last().toInt())
    }

    @Test
    fun `loud enough to hear, quiet enough not to startle`() {
        val peak = Tone.samples(track).maxOf { abs(it.toInt()) }

        assertTrue("silent: $peak", peak > 2_000)
        assertTrue("too loud: $peak", peak < 4_000)
    }

    @Test
    fun `different tracks sound different`() {
        assertFalse(Tone.samples(track).contentEquals(Tone.samples(other)))
    }

    @Test
    fun `the same track always sounds the same`() {
        assertTrue(Tone.samples(track).contentEquals(Tone.samples(track)))
    }

    @Test
    fun `pcm output is signed 16 bit little endian`() {
        val bytes = Tone.pcm16(shortArrayOf(0x1234, -2, 0))

        assertEquals(6, bytes.size)
        assertEquals("low byte first", 0x34.toByte(), bytes[0])
        assertEquals("then the high byte", 0x12.toByte(), bytes[1])
        assertEquals(0xFE.toByte(), bytes[2])
        assertEquals(0xFF.toByte(), bytes[3])
        assertEquals(0, bytes[4].toInt())
        assertEquals(0, bytes[5].toInt())
    }
}
