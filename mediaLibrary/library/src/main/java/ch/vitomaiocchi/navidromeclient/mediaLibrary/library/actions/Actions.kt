package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.actions

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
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
        val previous = local.track(trackId)
        if (previous != null) local.updateTrack(previous.copy(userRating = rating))
        try {
            remote.setRating(trackId, rating)
        } catch (e: Exception) {
            if (previous != null) local.updateTrack(previous)
            throw e
        }
    }

    suspend fun setStarred(id: String, starred: Boolean) {
        remote.setStarred(id, starred)
        val at = if (starred) System.currentTimeMillis() else null
        // The id may name a track, an album or an artist - the server's star call
        // takes any of them. Mirror the flag on whichever row the cache holds, so a
        // starred row is not read back unstarred until some later refresh.
        local.track(id)?.let { return local.updateTrack(it.copy(starredAt = at)) }
        local.album(id)?.let { return local.updateAlbum(it.copy(starredAt = at)) }
        local.artist(id)?.let { local.updateArtist(it.copy(starredAt = at)) }
    }

    suspend fun scrobble(trackId: String, timestamp: Duration) {
        remote.scrobble(trackId, timestamp.inWholeMilliseconds)
    }
}
