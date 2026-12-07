/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
OfflineAudio implementation: downloads the given tracks to disk and resolves audio sources.
*/

@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ch.vitomaiocchi.navidromeclient.mediaLibrary.mediaSources

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.OfflineAudio
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.DownloadProgress
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okio.Buffer
import okio.buffer
import okio.sink

class DiskOfflineAudio(context: Context, private val remote: RemoteLibrary) : OfflineAudio {
    private val offlineDir = File(context.applicationContext.filesDir, "offline")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _offlineTracks = MutableStateFlow<Set<String>>(emptySet())
    override val offlineTracks: StateFlow<Set<String>> = _offlineTracks.asStateFlow()

    private val _progress = MutableStateFlow(DownloadProgress(null, 0, 0))
    override val progress: StateFlow<DownloadProgress> = _progress.asStateFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val version = MutableStateFlow(0L)
    private val requestLock = Any()

    @Volatile
    private var latest: OfflineRequest? = null

    private val startup = scope.launch {
        offlineDir.mkdirs()
        val files = offlineDir.listFiles() ?: return@launch
        files.filter { it.isFile && it.name.endsWith(PART_SUFFIX) }.forEach { it.delete() }
        val tracks = files
            .filter { it.isFile && !it.name.endsWith(PART_SUFFIX) }
            .mapTo(HashSet()) { it.name }
        publishTracks(tracks)
    }

    init {
        scope.launch {
            startup.join()
            for (unit in wake) {
                while (true) {
                    val request = latest ?: break
                    process(request)
                    if (request.version == version.value) break
                }
                val tracks = _offlineTracks.value
                _progress.value = DownloadProgress(null, tracks.size, tracks.size)
            }
        }
    }

    override fun setOfflineSet(trackIds: List<String>, maxMb: Int) {
        synchronized(requestLock) {
            val next = version.value + 1
            version.value = next
            latest = OfflineRequest(trackIds.toList(), maxMb, next)
        }
        wake.trySend(Unit)
    }

    override suspend fun audioSource(trackId: String): AudioSource =
        if (trackId in offlineTracks.value) {
            AudioSource.File(File(offlineDir, safeFileName(trackId)).absolutePath)
        } else {
            AudioSource.Network(remote.streamUrl(trackId))
        }

    private suspend fun process(request: OfflineRequest) {
        val ids = request.trackIds.distinct()
        val wanted = ids.toHashSet()
        val budget = request.maxMb.toLong() * 1024L * 1024L
        offlineDir.mkdirs()

        val before = offlineDir.listFiles()?.filter { it.isFile } ?: emptyList()
        for (file in before) {
            if (file.name.endsWith(PART_SUFFIX)) {
                val id = file.name.removeSuffix(PART_SUFFIX)
                if (id !in wanted) file.delete()
            } else if (file.name !in wanted) {
                file.delete()
            }
        }

        val presentFiles = offlineDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(PART_SUFFIX) }
            ?.associateBy { it.name }
            ?: emptyMap()
        val present = LinkedHashSet(presentFiles.keys.filter { it in wanted })
        publishTracks(present)
        if (!isCurrent(request)) return

        var used = 0L
        var stopped = false
        _progress.value = DownloadProgress(null, present.size, ids.size)

        for (id in ids) {
            if (!isCurrent(request)) return
            val existing = presentFiles[id]
            if (existing != null) {
                used += existing.length()
                continue
            }
            if (stopped || used >= budget) {
                stopped = true
                continue
            }

            var downloaded: Long? = null
            var stale = false
            while (downloaded == null) {
                if (!isCurrent(request)) return
                if (remote.connection.value != Connection.ONLINE) {
                    awaitOnlineOrNew(request.version)
                    if (!isCurrent(request)) return
                    continue
                }
                _progress.value = DownloadProgress(id, present.size, ids.size)
                try {
                    downloaded = downloadToPart(id, request.version)
                } catch (e: StaleDownload) {
                    stale = true
                    break
                } catch (e: IOException) {
                    deletePart(id)
                    if (remote.connection.value != Connection.ONLINE) {
                        awaitOnlineOrNew(request.version)
                        if (!isCurrent(request)) return
                        continue
                    }
                    break
                }
            }
            if (stale) return

            val size = downloaded ?: continue
            if (used + size > budget) {
                File(offlineDir, safeFileName(id)).delete()
                _progress.value = DownloadProgress(null, present.size, present.size)
                return
            }
            used += size
            present.add(id)
            publishTracks(present)
        }

        if (!isCurrent(request)) return
        _progress.value = DownloadProgress(null, present.size, present.size)
    }

    private suspend fun downloadToPart(trackId: String, requestVersion: Long): Long {
        val url = remote.streamUrl(trackId)
        val part = partFile(trackId)
        val target = File(offlineDir, safeFileName(trackId))
        offlineDir.mkdirs()

        val response = withContext(Dispatchers.IO) {
            mediaHttpClient.newCall(Request.Builder().url(url).build()).await()
        }
        response.use { result ->
            if (!result.isSuccessful) throw IOException("audio HTTP ${result.code}")
            withContext(Dispatchers.IO) {
                try {
                    result.body.source().use { source ->
                        part.sink().buffer().use { sink ->
                            val buffer = Buffer()
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                if (!stillWanted(trackId, requestVersion)) throw StaleDownload()
                                val read = source.read(buffer, COPY_BUFFER)
                                if (read < 0) break
                                sink.write(buffer, buffer.size)
                            }
                            sink.flush()
                        }
                    }
                    moveReplacing(part, target)
                } catch (t: Throwable) {
                    part.delete()
                    throw t
                }
            }
        }
        return target.length()
    }

    private suspend fun awaitOnlineOrNew(requestVersion: Long) {
        if (remote.connection.value == Connection.ONLINE) return
        merge(
            remote.connection.map { it == Connection.ONLINE },
            version.map { it != requestVersion },
        ).first { it }
    }

    private fun isCurrent(request: OfflineRequest): Boolean = version.value == request.version

    private fun stillWanted(trackId: String, requestVersion: Long): Boolean {
        if (version.value == requestVersion) return true
        return latest?.trackIds?.contains(trackId) == true
    }

    private fun publishTracks(tracks: Set<String>) {
        if (_offlineTracks.value != tracks) _offlineTracks.value = tracks
    }

    private fun partFile(trackId: String): File =
        File(offlineDir, "${safeFileName(trackId)}$PART_SUFFIX")

    private fun deletePart(trackId: String) {
        partFile(trackId).delete()
    }

    private fun moveReplacing(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private data class OfflineRequest(
        val trackIds: List<String>,
        val maxMb: Int,
        val version: Long,
    )

    private class StaleDownload : Exception()

    private companion object {
        const val PART_SUFFIX = ".part"
        const val COPY_BUFFER = 64L * 1024L
    }
}
