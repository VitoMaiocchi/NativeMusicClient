/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Write operations for the library: rating, starring and scrobbling. Each keeps the local cache and the remote server in step and rolls back local changes when the server refuses.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.actions

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import kotlin.time.Duration

internal class Actions(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) {

    suspend fun setRating(item: MediaItem, rating: Int) {
        when (item) {
            is Track -> local.track(item.id)?.let { row ->
                return writeRating(item.id, rating, row.userRating) { local.updateTrack(row.copy(userRating = it)) }
            }

            is Album -> local.album(item.id)?.let { row ->
                return writeRating(item.id, rating, row.userRating) { local.updateAlbum(row.copy(userRating = it)) }
            }

            is Artist -> local.artist(item.id)?.let { row ->
                return writeRating(item.id, rating, row.userRating) { local.updateArtist(row.copy(userRating = it)) }
            }

            is Playlist -> return
        }
        remote.setRating(item.id, rating)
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

    suspend fun setStarred(item: MediaItem, starred: Boolean) {
        if (item is Playlist) return
        remote.setStarred(item.id, starred)
        val at = if (starred) System.currentTimeMillis() else null
        when (item) {
            is Track -> local.track(item.id)?.let { local.updateTrack(it.copy(starredAt = at)) }
            is Album -> local.album(item.id)?.let { local.updateAlbum(it.copy(starredAt = at)) }
            is Artist -> local.artist(item.id)?.let { local.updateArtist(it.copy(starredAt = at)) }
            is Playlist -> Unit
        }
    }

    suspend fun scrobble(trackId: String, timestamp: Duration) {
        remote.scrobble(trackId, timestamp.inWholeMilliseconds)
    }
}
