/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
LibraryCache implementation on SQLite.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LibraryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Change
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ListInfo
import kotlinx.coroutines.flow.Flow

class SqliteLibraryCache(context: Context) : LibraryCache {
    override suspend fun track(id: String): LibTrack? = TODO()
    override suspend fun album(id: String): LibAlbum? = TODO()
    override suspend fun artist(id: String): LibArtist? = TODO()
    override suspend fun playlist(id: String): LibPlaylist? = TODO()
    override suspend fun tracks(ids: List<String>): List<LibTrack?> = TODO()

    override suspend fun putTracks(tracks: List<LibTrack>): Unit = TODO()
    override suspend fun putAlbums(albums: List<LibAlbum>): Unit = TODO()
    override suspend fun putArtists(artists: List<LibArtist>): Unit = TODO()
    override suspend fun putPlaylists(playlists: List<LibPlaylist>): Unit = TODO()

    override suspend fun listPage(list: AbstractList<*>, offset: Int, size: Int): List<String?> = TODO()
    override suspend fun listInfo(list: AbstractList<*>): ListInfo? = TODO()
    override suspend fun putListPage(list: AbstractList<*>, offset: Int, ids: List<String>, total: Int): Unit = TODO()
    override suspend fun clearList(list: AbstractList<*>): Unit = TODO()

    override suspend fun replaceStarred(tracks: Set<String>, albums: Set<String>, artists: Set<String>): Unit = TODO()
    override suspend fun setRating(id: String, rating: Int): Unit = TODO()
    override suspend fun setStarred(id: String, starred: Boolean): Unit = TODO()

    override val changes: Flow<Change> get() = TODO()
}
