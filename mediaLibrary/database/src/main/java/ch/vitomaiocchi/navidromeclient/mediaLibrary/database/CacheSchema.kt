/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Defines the SQLite schema for the library cache and maps every AbstractList variant to its stable cache key.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList

internal object CacheSchema {
    const val DB_NAME = "library_cache.db"
    const val VERSION = 1

    val TABLES = listOf("track", "album", "artist", "playlist", "list_entry", "list_info")

    val CREATE = listOf(
        """
        CREATE TABLE IF NOT EXISTS track(
            id TEXT PRIMARY KEY,
            title TEXT,
            artist TEXT,
            artist_id TEXT,
            album_id TEXT,
            cover_art TEXT,
            user_rating INTEGER,
            duration_ms INTEGER,
            play_count INTEGER,
            play_date INTEGER,
            created_at INTEGER,
            starred_at INTEGER,
            track_number INTEGER,
            disc_number INTEGER,
            year INTEGER,
            size INTEGER
        ) WITHOUT ROWID
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS album(
            id TEXT PRIMARY KEY,
            name TEXT,
            artist TEXT,
            artist_id TEXT,
            cover_art TEXT,
            user_rating INTEGER,
            play_count INTEGER,
            play_date INTEGER,
            created_at INTEGER,
            starred_at INTEGER,
            song_count INTEGER,
            year INTEGER
        ) WITHOUT ROWID
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS artist(
            id TEXT PRIMARY KEY,
            name TEXT,
            cover_art TEXT,
            user_rating INTEGER,
            play_count INTEGER,
            play_date INTEGER,
            created_at INTEGER,
            starred_at INTEGER,
            album_count INTEGER
        ) WITHOUT ROWID
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS playlist(
            id TEXT PRIMARY KEY,
            name TEXT,
            cover_art TEXT,
            song_count INTEGER,
            duration_ms INTEGER,
            created_at INTEGER,
            updated_at INTEGER,
            owner_name TEXT
        ) WITHOUT ROWID
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS list_entry(
            list_key TEXT,
            pos INTEGER,
            item_id TEXT,
            PRIMARY KEY(list_key, pos)
        ) WITHOUT ROWID
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS list_info(
            list_key TEXT PRIMARY KEY,
            total INTEGER,
            fetched_at INTEGER
        ) WITHOUT ROWID
        """.trimIndent(),
    )

    val TRACK_COLUMNS = listOf(
        "id", "title", "artist", "artist_id", "album_id", "cover_art", "user_rating",
        "duration_ms", "play_count", "play_date", "created_at", "starred_at",
        "track_number", "disc_number", "year", "size",
    )

    val ALBUM_COLUMNS = listOf(
        "id", "name", "artist", "artist_id", "cover_art", "user_rating", "play_count",
        "play_date", "created_at", "starred_at", "song_count", "year",
    )

    val ARTIST_COLUMNS = listOf(
        "id", "name", "cover_art", "user_rating", "play_count", "play_date",
        "created_at", "starred_at", "album_count",
    )

    val PLAYLIST_COLUMNS = listOf(
        "id", "name", "cover_art", "song_count", "duration_ms", "created_at",
        "updated_at", "owner_name",
    )
}

internal fun AbstractList<*>.cacheKey(): String? = when (this) {
    is TrackList.Album -> "t:album:$albumId"
    is TrackList.Playlist -> "t:playlist:$playlistId"
    is TrackList.Library -> "t:lib:${sortType.name}:${sortOrder.name}:$query"
    TrackList.Empty -> "t:empty"
    is AlbumList.Artist -> "al:artist:$artistId"
    is AlbumList.Library -> "al:lib:${sortType.name}:${sortOrder.name}:$query"
    is ArtistList.Library -> "ar:lib:${sortType.name}:${sortOrder.name}:$query"
    PlaylistList -> "pl"
}
