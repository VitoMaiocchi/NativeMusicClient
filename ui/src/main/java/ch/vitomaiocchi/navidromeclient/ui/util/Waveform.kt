package ch.vitomaiocchi.navidromeclient.ui.util

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

internal const val WaveformBars = 72

private const val SampleWindowMicros = 60_000L
private const val CodecTimeoutMicros = 10_000L
private const val MaxCodecSteps = 400
private const val CachedWaveforms = 32

private val waveformCache = object : LinkedHashMap<String, FloatArray>(CachedWaveforms, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?) = size > CachedWaveforms
}

@Composable
internal fun rememberWaveform(
    id: String?,
    duration: Duration,
    source: suspend () -> AudioSource,
): FloatArray? {
    var levels by remember(id) { mutableStateOf(id?.let { waveformCache[it] }) }
    LaunchedEffect(id) {
        if (id == null || waveformCache.containsKey(id)) return@LaunchedEffect
        val audio = runCatching { withContext(Dispatchers.IO) { source() } }.getOrNull() ?: return@LaunchedEffect
        var latest: FloatArray? = null
        waveformLevels(audio, duration.inWholeMicroseconds).collect {
            latest = it
            levels = it
        }
        latest?.let { waveformCache[id] = it }
    }
    return levels
}

private fun waveformLevels(source: AudioSource, fallbackDurationMicros: Long): Flow<FloatArray> = flow {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        when (source) {
            is AudioSource.File -> extractor.setDataSource(source.path)
            is AudioSource.Network -> extractor.setDataSource(source.url, source.headers)
            AudioSource.Failed -> return@flow
        }
        val index = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return@flow
        val format = extractor.getTrackFormat(index)
        extractor.selectTrack(index)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec = decoder
        decoder.configure(format, null, null, 0)
        decoder.start()

        val durationMicros = if (format.containsKey(MediaFormat.KEY_DURATION)) {
            format.getLong(MediaFormat.KEY_DURATION)
        } else {
            fallbackDurationMicros
        }
        if (durationMicros <= 0) return@flow

        val levels = FloatArray(WaveformBars) { Float.NaN }
        for (bar in 0 until WaveformBars) {
            currentCoroutineContext().ensureActive()
            val at = durationMicros * (2 * bar + 1) / (2 * WaveformBars)
            extractor.seekTo(at, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            decoder.flush()
            levels[bar] = loudness(extractor, decoder, at)
            emit(levels.copyOf())
        }
    } catch (error: Exception) {
        if (error is CancellationException) throw error
    } finally {
        codec?.runCatching { stop() }
        codec?.release()
        extractor.release()
    }
}.flowOn(Dispatchers.IO)

private fun loudness(extractor: MediaExtractor, codec: MediaCodec, from: Long): Float {
    val info = MediaCodec.BufferInfo()
    var inputDone = false
    var squares = 0.0
    var samples = 0L

    fun level() = if (samples == 0L) 0f else sqrt(squares / samples).toFloat()

    repeat(MaxCodecSteps) {
        if (!inputDone) {
            val input = codec.dequeueInputBuffer(CodecTimeoutMicros)
            if (input >= 0) {
                val read = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
                if (read < 0) {
                    codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(input, 0, read, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
        }

        val output = codec.dequeueOutputBuffer(info, CodecTimeoutMicros)
        if (output >= 0) {
            val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            if (info.size > 0 && info.presentationTimeUs >= from) {
                val pcm = codec.getOutputBuffer(output)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                while (pcm.hasRemaining()) {
                    val sample = pcm.get() / 32768.0
                    squares += sample * sample
                    samples++
                }
            }
            codec.releaseOutputBuffer(output, false)
            if (ended || info.presentationTimeUs >= from + SampleWindowMicros) return level()
        }
    }
    return level()
}
