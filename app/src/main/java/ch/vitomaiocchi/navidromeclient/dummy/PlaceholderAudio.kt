package ch.vitomaiocchi.navidromeclient.dummy

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track

/**
 * Plays [Tone] through the audio device in place of a stream. Silent where there
 * is no audio output - the JVM the unit tests run on - and never throws at the
 * caller: playback failing must not take the ui down with it.
 */
internal class PlaceholderAudio {

    private var tone: AudioTrack? = null
    private var toneId: String? = null

    /** Cleared once the platform refuses to hand out an AudioTrack, so we stop retrying. */
    private var available = true

    /** Starts [next], or picks up where a tone for the same track left off. */
    fun play(next: Track) {
        val loaded = tone
        if (loaded != null && toneId == next.id) {
            // Same track: this is a resume, not a restart.
            try {
                loaded.play()
            } catch (e: Exception) {
                // Fall through to building a fresh tone next time round.
            }
            return
        }
        if (!available) return
        try {
            release()
            tone = build(next).also { it.play() }
            toneId = next.id
        } catch (e: Exception) {
            available = false
            release()
        }
    }

    fun pause() {
        try {
            tone?.pause()
        } catch (e: Exception) {
            // Nothing to pause.
        }
    }

    fun stop() {
        try {
            tone?.stop()
        } catch (e: Exception) {
            // Already stopped or never started.
        }
        release()
    }

    private fun build(tone: Track): AudioTrack {
        val samples = Tone.samples(tone)
        val bytes = Tone.pcm16(samples)
        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(Tone.SampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bytes.size)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        audioTrack.write(bytes, 0, bytes.size)
        audioTrack.setLoopPoints(0, samples.size, -1)
        return audioTrack
    }

    private fun release() {
        try {
            tone?.release()
        } catch (e: Exception) {
            // Nothing left to release.
        }
        tone = null
        toneId = null
    }
}
