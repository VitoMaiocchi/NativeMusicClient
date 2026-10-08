package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.actions

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.onCache
import kotlin.time.Duration

/**
 * Everything [MediaLibrary][ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary]
 * can *do* rather than read: rate a track, star or unstar it, scrobble a play.
 * Each is a write that keeps the cache and the server in step.
 */
internal class Actions(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) {

    suspend fun setRating(trackId: String, rating: Int) {
        // Reflect the change locally so a TOP_RATED list moves at once, and put
        // it back if the server refuses it.
        val previous = onCache { local.track(trackId) }
        if (previous != null) onCache { local.updateTrack(previous.copy(userRating = rating)) }
        try {
            remote.setRating(trackId, rating)
        } catch (e: Exception) {
            if (previous != null) onCache { local.updateTrack(previous) }
            throw e
        }
    }

    suspend fun setStarred(id: String, starred: Boolean) {
        remote.setStarred(id, starred)
        val track = onCache { local.track(id) } ?: return
        val at = if (starred) System.currentTimeMillis() else null
        onCache { local.updateTrack(track.copy(starredAt = at)) }
    }

    suspend fun scrobble(trackId: String, timestamp: Duration) {
        remote.scrobble(trackId, timestamp.inWholeMilliseconds)
    }
}
