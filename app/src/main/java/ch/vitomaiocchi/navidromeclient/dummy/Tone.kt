package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * What a track sounds like with no stream to play: one second of quiet sine,
 * looped forever, pitched by the track id so tracks can be told apart by ear.
 * Kept apart from the audio device so the numbers can be tested on their own.
 */
internal object Tone {

    const val SampleRate = 44_100

    private const val FadeSamples = SampleRate / 100
    private const val A3 = 220.0
    private const val Amplitude = 0.12

    /** One second of mono sine, faded at both ends so the loop does not click. */
    fun samples(track: Track): ShortArray {
        val frequency = frequency(track)
        return ShortArray(SampleRate) { i ->
            val head = i.toDouble() / FadeSamples
            val tail = (SampleRate - 1 - i).toDouble() / FadeSamples
            val envelope = minOf(1.0, head, tail)
            val wave = sin(2 * PI * frequency * i / SampleRate)
            (wave * envelope * Amplitude * Short.MAX_VALUE).toInt().toShort()
        }
    }

    /** Signed 16-bit little endian, which is the layout AudioTrack expects. */
    fun pcm16(samples: ShortArray): ByteArray = ByteArray(samples.size * 2).also { out ->
        samples.forEachIndexed { i, sample ->
            val value = sample.toInt()
            out[i * 2] = (value and 0xFF).toByte()
            out[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
    }

    /** A semitone per hash step above A3. Two tracks are unlikely to share one. */
    private fun frequency(track: Track): Double {
        val semitone = (track.id.hashCode() % 12 + 12) % 12
        return A3 * 2.0.pow(semitone / 12.0)
    }
}
