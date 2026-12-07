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
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteStatement
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LibraryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Change
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ListInfo
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext

class SqliteLibraryCache(context: Context) : LibraryCache {
    private val helper = LibraryDbHelper(context.applicationContext)
    private val db: SQLiteDatabase by lazy { helper.writableDatabase }
    private val _changes = MutableSharedFlow<Change>(extraBufferCapacity = 64)

    init {
        helper.setWriteAheadLoggingEnabled(true)
    }

    override val changes: Flow<Change> = _changes

    override suspend fun track(id: String): LibTrack? = withContext(Dispatchers.IO) {
        queryOne("track", CacheSchema.TRACK_COLUMNS, id, ::decodeTrack)
    }

    override suspend fun album(id: String): LibAlbum? = withContext(Dispatchers.IO) {
        queryOne("album", CacheSchema.ALBUM_COLUMNS, id, ::decodeAlbum)
    }

    override suspend fun artist(id: String): LibArtist? = withContext(Dispatchers.IO) {
        queryOne("artist", CacheSchema.ARTIST_COLUMNS, id, ::decodeArtist)
    }

    override suspend fun playlist(id: String): LibPlaylist? = withContext(Dispatchers.IO) {
        queryOne("playlist", CacheSchema.PLAYLIST_COLUMNS, id, ::decodePlaylist)
    }

    override suspend fun tracks(ids: List<String>): List<LibTrack?> = withContext(Dispatchers.IO) {
        val found = HashMap<String, LibTrack>()
        ids.distinct().chunked(CHUNK).forEach { chunk ->
            db.rawQuery(
                "SELECT ${CacheSchema.TRACK_COLUMNS.joinToString(",")} FROM track WHERE id IN (${placeholders(chunk.size)})",
                chunk.toTypedArray(),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val item = decodeTrack(cursor)
                    found[item.id] = item
                }
            }
        }
        ids.map { found[it] }
    }

    override suspend fun putTracks(tracks: List<LibTrack>): Unit =
        putItems(tracks, "track", CacheSchema.TRACK_COLUMNS, ::decodeTrack, ::bindTrack, LibTrack::id)

    override suspend fun putAlbums(albums: List<LibAlbum>): Unit =
        putItems(albums, "album", CacheSchema.ALBUM_COLUMNS, ::decodeAlbum, ::bindAlbum, LibAlbum::id)

    override suspend fun putArtists(artists: List<LibArtist>): Unit =
        putItems(artists, "artist", CacheSchema.ARTIST_COLUMNS, ::decodeArtist, ::bindArtist, LibArtist::id)

    override suspend fun putPlaylists(playlists: List<LibPlaylist>): Unit =
        putItems(playlists, "playlist", CacheSchema.PLAYLIST_COLUMNS, ::decodePlaylist, ::bindPlaylist, LibPlaylist::id)

    override suspend fun listPage(list: AbstractList<*>, offset: Int, size: Int): List<String?> =
        withContext(Dispatchers.IO) {
            if (size <= 0) return@withContext emptyList()
            if (list == TrackList.Empty) return@withContext List(size) { null }
            val key = list.cacheKey() ?: return@withContext List(size) { null }
            val result = arrayOfNulls<String>(size)
            db.rawQuery(
                "SELECT pos,item_id FROM list_entry WHERE list_key=? AND pos>=? AND pos<?",
                arrayOf(key, offset.toString(), (offset + size).toString()),
            ).use { cursor ->
                val posIndex = cursor.getColumnIndexOrThrow("pos")
                val itemIndex = cursor.getColumnIndexOrThrow("item_id")
                while (cursor.moveToNext()) {
                    val slot = cursor.getInt(posIndex) - offset
                    if (slot in result.indices) result[slot] = cursor.getString(itemIndex)
                }
            }
            result.toList()
        }

    override suspend fun listInfo(list: AbstractList<*>): ListInfo? = withContext(Dispatchers.IO) {
        val key = list.cacheKey() ?: return@withContext null
        listInfoByKey(key)
    }

    override suspend fun putListPage(
        list: AbstractList<*>,
        offset: Int,
        ids: List<String>,
        total: Int,
    ): Unit = withContext(Dispatchers.IO) {
        val key = list.cacheKey() ?: return@withContext
        val now = System.currentTimeMillis()
        var changed = false
        db.beginTransactionNonExclusive()
        try {
            val stored = listInfoByKey(key)
            if (stored == null || stored.total != total) {
                db.execSQL(
                    "DELETE FROM list_entry WHERE list_key=? AND (pos<? OR pos>=?)",
                    arrayOf(key, offset.toString(), (offset + ids.size).toString()),
                )
                changed = true
            }
            if (db.delete("list_entry", "list_key=? AND pos>=?", arrayOf(key, total.toString())) > 0) {
                changed = true
            }
            val existing = positionsInRange(key, offset, offset + ids.size)
            db.compileStatement("INSERT OR REPLACE INTO list_entry(list_key,pos,item_id) VALUES(?,?,?)").use { insert ->
                ids.forEachIndexed { index, id ->
                    val pos = offset + index
                    if (pos < 0 || pos >= total) return@forEachIndexed
                    if (existing[pos] != id) changed = true
                    insert.clearBindings()
                    insert.bindString(1, key)
                    insert.bindLong(2, pos.toLong())
                    insert.bindString(3, id)
                    insert.executeInsert()
                }
            }
            db.compileStatement("INSERT OR REPLACE INTO list_info(list_key,total,fetched_at) VALUES(?,?,?)").use { info ->
                info.clearBindings()
                info.bindString(1, key)
                info.bindLong(2, total.toLong())
                info.bindLong(3, now)
                info.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (changed) _changes.emit(Change(emptySet(), setOf(list)))
    }

    override suspend fun clearList(list: AbstractList<*>): Unit = withContext(Dispatchers.IO) {
        val key = list.cacheKey() ?: return@withContext
        db.beginTransactionNonExclusive()
        try {
            db.delete("list_entry", "list_key=?", arrayOf(key))
            db.delete("list_info", "list_key=?", arrayOf(key))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        _changes.emit(Change(emptySet(), setOf(list)))
    }

    override suspend fun replaceStarred(
        tracks: Set<String>,
        albums: Set<String>,
        artists: Set<String>,
    ): Unit = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val changed = LinkedHashSet<String>()
        db.beginTransactionNonExclusive()
        try {
            changed += replaceStarredInTable("track", tracks, now)
            changed += replaceStarredInTable("album", albums, now)
            changed += replaceStarredInTable("artist", artists, now)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (changed.isNotEmpty()) _changes.emit(Change(changed, emptySet()))
    }

    override suspend fun setRating(id: String, rating: Int): Unit = withContext(Dispatchers.IO) {
        var changed = false
        db.beginTransactionNonExclusive()
        try {
            for (table in RATING_TABLES) {
                if (!exists(table, id)) continue
                db.compileStatement("UPDATE $table SET user_rating=? WHERE id=?").use { update ->
                    update.clearBindings()
                    update.bindLong(1, rating.toLong())
                    update.bindString(2, id)
                    update.executeUpdateDelete()
                }
                changed = true
                break
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (changed) _changes.emit(Change(setOf(id), emptySet()))
    }

    override suspend fun setStarred(id: String, starred: Boolean): Unit = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var changed = false
        db.beginTransactionNonExclusive()
        try {
            for (table in RATING_TABLES) {
                if (!exists(table, id)) continue
                val sql = if (starred) {
                    "UPDATE $table SET starred_at=COALESCE(starred_at, ?) WHERE id=?"
                } else {
                    "UPDATE $table SET starred_at=NULL WHERE id=?"
                }
                db.compileStatement(sql).use { update ->
                    update.clearBindings()
                    if (starred) {
                        update.bindLong(1, now)
                        update.bindString(2, id)
                    } else {
                        update.bindString(1, id)
                    }
                    update.executeUpdateDelete()
                }
                changed = true
                break
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (changed) _changes.emit(Change(setOf(id), emptySet()))
    }

    private suspend fun <T> putItems(
        items: List<T>,
        table: String,
        columns: List<String>,
        decode: (Cursor) -> T,
        bind: (SQLiteStatement, T) -> Unit,
        idOf: (T) -> String,
    ) {
        if (items.isEmpty()) return
        val changed = LinkedHashSet<String>()
        withContext(Dispatchers.IO) {
            db.beginTransactionNonExclusive()
            try {
                val existing = readExisting(table, columns, items.map(idOf).distinct(), decode, idOf)
                db.compileStatement(upsertSql(table, columns)).use { statement ->
                    for (item in items) {
                        val id = idOf(item)
                        if (existing[id] == item) continue
                        statement.clearBindings()
                        bind(statement, item)
                        statement.executeInsert()
                        changed += id
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (changed.isNotEmpty()) _changes.emit(Change(changed, emptySet()))
    }

    private fun <T> readExisting(
        table: String,
        columns: List<String>,
        ids: List<String>,
        decode: (Cursor) -> T,
        idOf: (T) -> String,
    ): Map<String, T> {
        val result = HashMap<String, T>()
        ids.chunked(CHUNK).forEach { chunk ->
            db.rawQuery(
                "SELECT ${columns.joinToString(",")} FROM $table WHERE id IN (${placeholders(chunk.size)})",
                chunk.toTypedArray(),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val item = decode(cursor)
                    result[idOf(item)] = item
                }
            }
        }
        return result
    }

    private fun <T> queryOne(
        table: String,
        columns: List<String>,
        id: String,
        decode: (Cursor) -> T,
    ): T? = db.rawQuery(
        "SELECT ${columns.joinToString(",")} FROM $table WHERE id=? LIMIT 1",
        arrayOf(id),
    ).use { cursor -> if (cursor.moveToFirst()) decode(cursor) else null }

    private fun positionsInRange(key: String, start: Int, end: Int): Map<Int, String> {
        val result = HashMap<Int, String>()
        db.rawQuery(
            "SELECT pos,item_id FROM list_entry WHERE list_key=? AND pos>=? AND pos<?",
            arrayOf(key, start.toString(), end.toString()),
        ).use { cursor ->
            val posIndex = cursor.getColumnIndexOrThrow("pos")
            val itemIndex = cursor.getColumnIndexOrThrow("item_id")
            while (cursor.moveToNext()) result[cursor.getInt(posIndex)] = cursor.getString(itemIndex)
        }
        return result
    }

    private fun listInfoByKey(key: String): ListInfo? =
        db.rawQuery(
            "SELECT total,fetched_at FROM list_info WHERE list_key=? LIMIT 1",
            arrayOf(key),
        ).use { cursor ->
            if (cursor.moveToFirst()) ListInfo(cursor.getInt(0), cursor.getLong(1)) else null
        }

    private fun exists(table: String, id: String): Boolean =
        db.rawQuery("SELECT 1 FROM $table WHERE id=? LIMIT 1", arrayOf(id)).use { it.moveToFirst() }

    private fun replaceStarredInTable(table: String, set: Set<String>, now: Long): Set<String> {
        val changed = LinkedHashSet<String>()
        db.rawQuery("SELECT id FROM $table WHERE starred_at IS NOT NULL", null).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                if (id !in set) changed += id
            }
        }
        val added = ArrayList<String>()
        if (set.isNotEmpty()) {
            set.chunked(CHUNK).forEach { chunk ->
                db.rawQuery(
                    "SELECT id FROM $table WHERE starred_at IS NULL AND id IN (${placeholders(chunk.size)})",
                    chunk.toTypedArray(),
                ).use { cursor ->
                    while (cursor.moveToNext()) added += cursor.getString(0)
                }
            }
        }
        changed += added
        if (changed.isNotEmpty()) {
            db.compileStatement("UPDATE $table SET starred_at=NULL WHERE id=?").use { clear ->
                for (id in changed) {
                    clear.clearBindings()
                    clear.bindString(1, id)
                    clear.executeUpdateDelete()
                }
            }
        }
        if (added.isNotEmpty()) {
            db.compileStatement("UPDATE $table SET starred_at=? WHERE id=?").use { star ->
                for (id in added) {
                    star.clearBindings()
                    star.bindLong(1, now)
                    star.bindString(2, id)
                    star.executeUpdateDelete()
                }
            }
        }
        return changed
    }

    private fun upsertSql(table: String, columns: List<String>): String =
        "INSERT OR REPLACE INTO $table(${columns.joinToString(",")}) VALUES(${placeholders(columns.size)})"

    private fun placeholders(count: Int): String = List(count) { "?" }.joinToString(",")

    private class LibraryDbHelper(context: Context) : SQLiteOpenHelper(
        context,
        CacheSchema.DB_NAME,
        null,
        CacheSchema.VERSION,
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            CacheSchema.CREATE.forEach(db::execSQL)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = recreate(db)

        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = recreate(db)

        private fun recreate(db: SQLiteDatabase) {
            CacheSchema.TABLES.forEach { db.execSQL("DROP TABLE IF EXISTS $it") }
            onCreate(db)
        }
    }

    private companion object {
        const val CHUNK = 500
        val RATING_TABLES = listOf("track", "album", "artist")
    }
}

private fun decodeTrack(cursor: Cursor): LibTrack = LibTrack(
    id = cursor.getString(0),
    title = cursor.getString(1).orEmpty(),
    artist = cursor.getString(2).orEmpty(),
    artistId = cursor.getString(3).orEmpty(),
    albumId = cursor.getString(4).orEmpty(),
    coverArt = cursor.getString(5).orEmpty(),
    userRating = cursor.getInt(6),
    duration = cursor.getLong(7).milliseconds,
    playCount = cursor.getLong(8),
    playDate = cursor.longOrNull(9),
    createdAt = cursor.longOrNull(10),
    starredAt = cursor.longOrNull(11),
    trackNumber = cursor.intOrNull(12),
    discNumber = cursor.intOrNull(13),
    year = cursor.intOrNull(14),
    size = cursor.longOrNull(15),
)

private fun decodeAlbum(cursor: Cursor): LibAlbum = LibAlbum(
    id = cursor.getString(0),
    name = cursor.getString(1).orEmpty(),
    artist = cursor.getString(2).orEmpty(),
    artistId = cursor.getString(3).orEmpty(),
    coverArt = cursor.getString(4).orEmpty(),
    userRating = cursor.getInt(5),
    playCount = cursor.getLong(6),
    playDate = cursor.longOrNull(7),
    createdAt = cursor.longOrNull(8),
    starredAt = cursor.longOrNull(9),
    songCount = cursor.getInt(10),
    year = cursor.intOrNull(11),
)

private fun decodeArtist(cursor: Cursor): LibArtist = LibArtist(
    id = cursor.getString(0),
    name = cursor.getString(1).orEmpty(),
    coverArt = cursor.getString(2).orEmpty(),
    userRating = cursor.getInt(3),
    playCount = cursor.getLong(4),
    playDate = cursor.longOrNull(5),
    createdAt = cursor.longOrNull(6),
    starredAt = cursor.longOrNull(7),
    albumCount = cursor.getInt(8),
)

private fun decodePlaylist(cursor: Cursor): LibPlaylist = LibPlaylist(
    id = cursor.getString(0),
    name = cursor.getString(1).orEmpty(),
    coverArt = cursor.getString(2).orEmpty(),
    songCount = cursor.getInt(3),
    duration = cursor.getLong(4).milliseconds,
    createdAt = cursor.longOrNull(5),
    updatedAt = cursor.longOrNull(6),
    ownerName = cursor.getString(7).orEmpty(),
)

private fun bindTrack(statement: SQLiteStatement, track: LibTrack) {
    statement.bindString(1, track.id)
    statement.bindString(2, track.title)
    statement.bindString(3, track.artist)
    statement.bindString(4, track.artistId)
    statement.bindString(5, track.albumId)
    statement.bindString(6, track.coverArt)
    statement.bindLong(7, track.userRating.toLong())
    statement.bindLong(8, track.duration.inWholeMilliseconds)
    statement.bindLong(9, track.playCount)
    statement.bindLongOrNull(10, track.playDate)
    statement.bindLongOrNull(11, track.createdAt)
    statement.bindLongOrNull(12, track.starredAt)
    statement.bindIntOrNull(13, track.trackNumber)
    statement.bindIntOrNull(14, track.discNumber)
    statement.bindIntOrNull(15, track.year)
    statement.bindLongOrNull(16, track.size)
}

private fun bindAlbum(statement: SQLiteStatement, album: LibAlbum) {
    statement.bindString(1, album.id)
    statement.bindString(2, album.name)
    statement.bindString(3, album.artist)
    statement.bindString(4, album.artistId)
    statement.bindString(5, album.coverArt)
    statement.bindLong(6, album.userRating.toLong())
    statement.bindLong(7, album.playCount)
    statement.bindLongOrNull(8, album.playDate)
    statement.bindLongOrNull(9, album.createdAt)
    statement.bindLongOrNull(10, album.starredAt)
    statement.bindLong(11, album.songCount.toLong())
    statement.bindIntOrNull(12, album.year)
}

private fun bindArtist(statement: SQLiteStatement, artist: LibArtist) {
    statement.bindString(1, artist.id)
    statement.bindString(2, artist.name)
    statement.bindString(3, artist.coverArt)
    statement.bindLong(4, artist.userRating.toLong())
    statement.bindLong(5, artist.playCount)
    statement.bindLongOrNull(6, artist.playDate)
    statement.bindLongOrNull(7, artist.createdAt)
    statement.bindLongOrNull(8, artist.starredAt)
    statement.bindLong(9, artist.albumCount.toLong())
}

private fun bindPlaylist(statement: SQLiteStatement, playlist: LibPlaylist) {
    statement.bindString(1, playlist.id)
    statement.bindString(2, playlist.name)
    statement.bindString(3, playlist.coverArt)
    statement.bindLong(4, playlist.songCount.toLong())
    statement.bindLong(5, playlist.duration.inWholeMilliseconds)
    statement.bindLongOrNull(6, playlist.createdAt)
    statement.bindLongOrNull(7, playlist.updatedAt)
    statement.bindString(8, playlist.ownerName)
}

private fun SQLiteStatement.bindLongOrNull(index: Int, value: Long?) {
    if (value == null) bindNull(index) else bindLong(index, value)
}

private fun SQLiteStatement.bindIntOrNull(index: Int, value: Int?) {
    if (value == null) bindNull(index) else bindLong(index, value.toLong())
}

private fun Cursor.longOrNull(index: Int): Long? =
    if (isNull(index)) null else getLong(index)

private fun Cursor.intOrNull(index: Int): Int? =
    if (isNull(index)) null else getInt(index)
