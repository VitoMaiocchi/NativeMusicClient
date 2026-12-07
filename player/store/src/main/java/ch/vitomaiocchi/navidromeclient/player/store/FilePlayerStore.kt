/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
PlayerStore implementation: writes the queue and playback state to disk in the background.
*/

package ch.vitomaiocchi.navidromeclient.player.store

import android.content.Context
import android.util.AtomicFile
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.QueueItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.player.interfaces.PlayerStore
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.Persisted
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedPlayback
import ch.vitomaiocchi.navidromeclient.player.interfaces.types.PersistedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.milliseconds

class FilePlayerStore(context: Context) : PlayerStore {
    private val queueFile = AtomicFile(File(context.filesDir, "player_queue.json"))
    private val playbackFile = AtomicFile(File(context.filesDir, "player_playback.json"))

    private val pendingQueue = AtomicReference<PersistedQueue?>(null)
    private val pendingPlayback = AtomicReference<PersistedPlayback?>(null)
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var writtenQueue: PersistedQueue? = null
    private var writtenPlayback: PersistedPlayback? = null
    private var hasWrittenQueue = false
    private var hasWrittenPlayback = false

    init {
        scope.launch {
            for (ignored in signal) {
                delay(300)
                writePending()
            }
        }
    }

    override fun saveQueue(queue: PersistedQueue) {
        pendingQueue.set(queue)
        signal.trySend(Unit)
    }

    override fun savePlayback(playback: PersistedPlayback) {
        pendingPlayback.set(playback)
        signal.trySend(Unit)
    }

    override suspend fun load(): Persisted = withContext(Dispatchers.IO) {
        Persisted(queue = readQueue(), playback = readPlayback())
    }

    private fun writePending() {
        val queue = pendingQueue.getAndSet(null)
        if (queue != null && (!hasWrittenQueue || queue != writtenQueue)) {
            if (writeFile(queueFile, queueToJson(queue))) {
                writtenQueue = queue
                hasWrittenQueue = true
            } else {
                pendingQueue.compareAndSet(null, queue)
            }
        }
        val playback = pendingPlayback.getAndSet(null)
        if (playback != null && (!hasWrittenPlayback || playback != writtenPlayback)) {
            if (writeFile(playbackFile, playbackToJson(playback))) {
                writtenPlayback = playback
                hasWrittenPlayback = true
            } else {
                pendingPlayback.compareAndSet(null, playback)
            }
        }
    }

    private fun writeFile(file: AtomicFile, json: JSONObject): Boolean = try {
        val stream = file.startWrite()
        try {
            stream.write(json.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
            true
        } catch (throwable: Throwable) {
            file.failWrite(stream)
            false
        }
    } catch (throwable: Throwable) {
        false
    }

    private fun readQueue(): PersistedQueue? {
        val json = readJson(queueFile) ?: return null
        return try {
            queueFromJson(json)
        } catch (throwable: Throwable) {
            queueFile.delete()
            null
        }
    }

    private fun readPlayback(): PersistedPlayback? {
        val json = readJson(playbackFile) ?: return null
        return try {
            playbackFromJson(json)
        } catch (throwable: Throwable) {
            playbackFile.delete()
            null
        }
    }

    private fun readJson(file: AtomicFile): JSONObject? {
        if (!file.baseFile.exists()) return null
        return try {
            val json = JSONObject(String(file.readFully(), Charsets.UTF_8))
            if (json.optInt("version", 0) != 1) {
                file.delete()
                null
            } else {
                json
            }
        } catch (throwable: Throwable) {
            file.delete()
            null
        }
    }

    private fun queueToJson(queue: PersistedQueue): JSONObject = JSONObject().apply {
        put("version", 1)
        put("context", trackListToJson(queue.context))
        put("contextNext", queue.contextNext)
        queue.contextAnchor?.let { put("contextAnchor", it) }
        put("contextHasMore", queue.contextHasMore)
        put("history", queueItemsToJson(queue.history))
        queue.current?.let { put("current", queueItemToJson(it)) }
        put("active", queueItemsToJson(queue.active))
        put("passive", queueItemsToJson(queue.passive))
        put("nextUid", queue.nextUid)
    }

    private fun queueFromJson(json: JSONObject): PersistedQueue = PersistedQueue(
        context = trackListFromJson(json.getJSONObject("context")),
        contextNext = json.getInt("contextNext"),
        contextAnchor = json.nullableString("contextAnchor"),
        contextHasMore = json.getBoolean("contextHasMore"),
        history = queueItemsFromJson(json.getJSONArray("history")),
        current = json.nullableQueueItem("current"),
        active = queueItemsFromJson(json.getJSONArray("active")),
        passive = queueItemsFromJson(json.getJSONArray("passive")),
        nextUid = json.getLong("nextUid"),
    )

    private fun playbackToJson(playback: PersistedPlayback): JSONObject = JSONObject().apply {
        put("version", 1)
        playback.currentUid?.let { put("currentUid", it) }
        put("position", playback.position.inWholeMilliseconds)
        put("wasPlaying", playback.wasPlaying)
    }

    private fun playbackFromJson(json: JSONObject): PersistedPlayback = PersistedPlayback(
        currentUid = if (json.has("currentUid") && !json.isNull("currentUid")) json.getLong("currentUid") else null,
        position = json.getLong("position").milliseconds,
        wasPlaying = json.getBoolean("wasPlaying"),
    )

    private fun trackListToJson(list: TrackList): JSONObject = when (list) {
        is TrackList.Album -> JSONObject().put("type", "album").put("albumId", list.albumId)
        is TrackList.Playlist -> JSONObject().put("type", "playlist").put("playlistId", list.playlistId)
        is TrackList.Library -> JSONObject()
            .put("type", "library")
            .put("sortType", list.sortType.name)
            .put("sortOrder", list.sortOrder.name)
            .put("query", list.query)
        TrackList.Empty -> JSONObject().put("type", "empty")
    }

    private fun trackListFromJson(json: JSONObject): TrackList = when (json.getString("type")) {
        "album" -> TrackList.Album(json.getString("albumId"))
        "playlist" -> TrackList.Playlist(json.getString("playlistId"))
        "library" -> TrackList.Library(
            sortType = SortType.valueOf(json.getString("sortType")),
            sortOrder = SortOrder.valueOf(json.getString("sortOrder")),
            query = json.getString("query"),
        )
        "empty" -> TrackList.Empty
        else -> throw IllegalArgumentException("unknown track list type")
    }

    private fun queueItemsToJson(items: List<QueueItem>): JSONArray =
        JSONArray(items.map { queueItemToJson(it) })

    private fun queueItemsFromJson(json: JSONArray): List<QueueItem> =
        (0 until json.length()).map { queueItemFromJson(json.getJSONObject(it)) }

    private fun queueItemToJson(item: QueueItem): JSONObject = JSONObject()
        .put("uid", item.uid)
        .put("track", trackToJson(item.track))

    private fun queueItemFromJson(json: JSONObject): QueueItem = QueueItem(
        uid = json.getLong("uid"),
        track = trackFromJson(json.getJSONObject("track")),
    )

    private fun trackToJson(track: Track): JSONObject = JSONObject().apply {
        put("id", track.id)
        put("coverArt", track.coverArt)
        put("title", track.title)
        put("artist", track.artist)
        put("artistId", track.artistId)
        put("albumId", track.albumId)
        put("userRating", track.userRating)
        put("duration", track.duration.inWholeMilliseconds)
        put("starred", track.starred)
    }

    private fun trackFromJson(json: JSONObject): Track = Track(
        id = json.getString("id"),
        coverArt = json.getString("coverArt"),
        title = json.getString("title"),
        artist = json.getString("artist"),
        artistId = json.getString("artistId"),
        albumId = json.getString("albumId"),
        userRating = json.getInt("userRating"),
        duration = json.getLong("duration").milliseconds,
        starred = json.optBoolean("starred", false),
    )

    private fun JSONObject.nullableString(key: String): String? =
        if (has(key) && !isNull(key)) getString(key) else null

    private fun JSONObject.nullableQueueItem(key: String): QueueItem? =
        if (has(key) && !isNull(key)) queueItemFromJson(getJSONObject(key)) else null
}
