/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Write operations for the library: rating, starring and scrobbling. Each keeps the local cache and the remote server in step and rolls back local changes when the server refuses.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.actions

import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import kotlin.time.Duration

internal class Actions(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) {

    suspend fun setRating(id: String, rating: Int) {
        local.track(id)?.let { row ->
            return writeRating(id, rating, row.userRating) { local.updateTrack(row.copy(userRating = it)) }
        }
        local.album(id)?.let { row ->
            return writeRating(id, rating, row.userRating) { local.updateAlbum(row.copy(userRating = it)) }
        }
        local.artist(id)?.let { row ->
            return writeRating(id, rating, row.userRating) { local.updateArtist(row.copy(userRating = it)) }
        }
        remote.setRating(id, rating)
    }

    private suspend fun writeRating(
        id: String,
        rating: Int,
        previous: Int,
        write: suspend (Int) -> Unit,
    ) {
        write(rating)
        try {
            remote.setRating(id, rating)
        } catch (e: Exception) {
            write(previous)
            throw e
        }
    }

    suspend fun setStarred(id: String, starred: Boolean) {
        remote.setStarred(id, starred)
        val at = if (starred) System.currentTimeMillis() else null
        local.track(id)?.let { return local.updateTrack(it.copy(starredAt = at)) }
        local.album(id)?.let { return local.updateAlbum(it.copy(starredAt = at)) }
        local.artist(id)?.let { local.updateArtist(it.copy(starredAt = at)) }
    }

    suspend fun scrobble(trackId: String, timestamp: Duration) {
        remote.scrobble(trackId, timestamp.inWholeMilliseconds)
    }
}
