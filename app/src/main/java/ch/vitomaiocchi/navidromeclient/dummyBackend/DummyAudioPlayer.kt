/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Plays the audio source supplied by the MediaLibrary through one platform MediaPlayer.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource

internal class DummyAudioPlayer(private val context: Context? = null) {

    private var player: MediaPlayer? = null
    private var prepared = false
    private var startWhenReady = false
    private var pendingSeekMs = 0L

    fun play(source: AudioSource, positionMs: Long = 0L, expectedDurationMs: Long = 0L): Boolean {
        stop()
        val mediaPlayer = create(source) ?: return false
        player = mediaPlayer
        prepared = false
        startWhenReady = true
        pendingSeekMs = positionMs.coerceAtLeast(0L)
        mediaPlayer.setOnPreparedListener { mp ->
            if (player !== mp) return@setOnPreparedListener
            prepared = true
            val mediaDuration = runCatching { mp.duration }.getOrDefault(-1)
            mp.isLooping = expectedDurationMs > 0 && mediaDuration > 0 && mediaDuration < expectedDurationMs
            if (pendingSeekMs > 0L) runCatching { mp.seekTo(pendingSeekMs, MediaPlayer.SEEK_CLOSEST) }
            pendingSeekMs = 0L
            if (startWhenReady) runCatching { mp.start() }
        }
        mediaPlayer.setOnErrorListener { mp, _, _ ->
            if (player === mp) release()
            true
        }
        return runCatching { mediaPlayer.prepareAsync() }
            .onFailure { release() }
            .isSuccess
    }

    fun pause() {
        startWhenReady = false
        if (prepared) runCatching { player?.pause() }
    }

    fun resume(): Boolean {
        val mediaPlayer = player ?: return false
        startWhenReady = true
        if (prepared) runCatching { mediaPlayer.start() }
        return true
    }

    fun stop() {
        startWhenReady = false
        release()
    }

    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        if (prepared) {
            runCatching { player?.seekTo(target, MediaPlayer.SEEK_CLOSEST) }
        } else {
            pendingSeekMs = target
        }
    }

    private fun create(source: AudioSource): MediaPlayer? {
        val mediaPlayer = MediaPlayer()
        return try {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            when (source) {
                is AudioSource.Network -> {
                    if (source.url.isBlank()) {
                        mediaPlayer.release()
                        return null
                    }
                    val appContext = context
                    if (source.headers.isEmpty() || appContext == null) {
                        mediaPlayer.setDataSource(source.url)
                    } else {
                        mediaPlayer.setDataSource(appContext, Uri.parse(source.url), source.headers)
                    }
                }

                is AudioSource.File -> {
                    if (source.path.isBlank()) {
                        mediaPlayer.release()
                        return null
                    }
                    mediaPlayer.setDataSource(source.path)
                }

                AudioSource.Failed -> {
                    mediaPlayer.release()
                    return null
                }
            }
            mediaPlayer
        } catch (e: Exception) {
            mediaPlayer.release()
            null
        }
    }

    private fun release() {
        val current = player ?: return
        player = null
        prepared = false
        runCatching { current.stop() }
        runCatching { current.reset() }
        runCatching { current.release() }
    }
}
