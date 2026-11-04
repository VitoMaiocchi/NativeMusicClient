/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Synthesizes a simple looping motif with AudioTrack so playback is audible.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

internal class DummyAudioPlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    fun start(seed: Int) {
        stop()
        job = scope.launch { playLoop(seed) }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun playLoop(seed: Int) {
        val track = runCatching { buildTrack() }.getOrNull() ?: return
        try {
            track.play()
            val buffer = ShortArray(BufferSamples)
            var step = 0
            var phase = 0.0
            var elapsedInStep = 0
            while (coroutineContext.isActive) {
                val note = Notes[Math.floorMod(step + seed, Notes.size)]
                val frequency = BaseFrequency * 2.0.pow(note / 12.0)
                for (i in buffer.indices) {
                    val positionInStep = elapsedInStep + i
                    val envelope = if (positionInStep < NotesPerStep / 4) {
                        positionInStep.toDouble() / (NotesPerStep / 4)
                    } else {
                        1.0 - (positionInStep - NotesPerStep / 4).toDouble() / (NotesPerStep * 3 / 4)
                    }
                    phase += 2.0 * PI * frequency / SampleRate
                    if (phase > 2.0 * PI) phase -= 2.0 * PI
                    val value = sin(phase) * 0.18 + sin(phase * 2.0) * 0.06
                    buffer[i] = (value * envelope * Short.MAX_VALUE).toInt().toShort()
                }
                track.write(buffer, 0, buffer.size)
                elapsedInStep += buffer.size
                if (elapsedInStep >= NotesPerStep) {
                    elapsedInStep -= NotesPerStep
                    step++
                }
            }
        } catch (e: Exception) {
            return
        } finally {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.release() }
        }
    }

    private fun buildTrack(): AudioTrack {
        val minimum = AudioTrack.getMinBufferSize(SampleRate, ChannelConfig, Encoding)
        val size = if (minimum > 0) minimum * 2 else BufferSamples * 2
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SampleRate)
                    .setEncoding(Encoding)
                    .setChannelMask(ChannelConfig)
                    .build()
            )
            .setBufferSizeInBytes(size)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private companion object {
        const val SampleRate = 44100

        const val Encoding = AudioFormat.ENCODING_PCM_16BIT

        const val ChannelConfig = AudioFormat.CHANNEL_OUT_MONO

        const val BufferSamples = 1024

        const val NotesPerStep = SampleRate / 4

        const val BaseFrequency = 220.0

        val Notes = intArrayOf(0, 3, 5, 7, 10, 12, 10, 7)
    }
}
