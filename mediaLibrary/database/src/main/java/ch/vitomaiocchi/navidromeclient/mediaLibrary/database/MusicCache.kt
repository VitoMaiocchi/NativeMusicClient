package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * The persistent cache, as a plain synchronous SQLite database.
 *
 * It only ever stores rows: there is no table for a list's order or its length,
 * because every list the library asks for is *derived* from the rows with an
 * `ORDER BY`. That is what keeps the store small - a list is a query, not a
 * thing to maintain.
 *
 * The cache is disposable: it mirrors what the server already has, so a schema
 * change simply drops it and starts again.
 */
class MusicCache(private val helper: SQLiteOpenHelper) {

    fun <T> query(query: String, args: Array<String>? = null, map: (Cursor) -> T): List<T> =
        helper.readableDatabase.rawQuery(query, args).use { cursor ->
            val out = ArrayList<T>(cursor.count)
            while (cursor.moveToNext()) out += map(cursor)
            out
        }

    fun <T> queryFirst(query: String, args: Array<String>? = null, map: (Cursor) -> T): T? =
        helper.readableDatabase.rawQuery(query, args).use { cursor ->
            if (cursor.moveToFirst()) map(cursor) else null
        }

    fun replace(table: String, values: ContentValues) {
        helper.writableDatabase.insertWithOnConflict(
            table,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun replaceAll(table: String, rows: List<ContentValues>) {
        if (rows.isEmpty()) return
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            rows.forEach { db.insertWithOnConflict(table, null, it, SQLiteDatabase.CONFLICT_REPLACE) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Runs [block] in one transaction, so a page or a playlist lands all at once. */
    fun <T> transaction(block: (SQLiteDatabase) -> T): T {
        val db = helper.writableDatabase
        db.beginTransaction()
        return try {
            block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        fun open(context: Context): MusicCache = MusicCache(CacheDbHelper(context))

        /** A throwaway cache in memory, for tests. */
        fun inMemory(context: Context): MusicCache = MusicCache(InMemoryDbHelper(context))
    }
}

private class InMemoryDbHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    null,
    null,
    SCHEMA_VERSION,
) {
    override fun onCreate(db: SQLiteDatabase) = createSchema(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = resetSchema(db)

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = resetSchema(db)
}

/**
 * Bumped above the version the Room-backed `music.db` shipped with, so a device
 * that already has that file rebuilds it here instead of trying to read tables
 * this schema does not have. The file name stays the same on purpose: the old
 * cache *is* this cache's predecessor, and replacing it is the whole point.
 */
private const val SCHEMA_VERSION = 3

private class CacheDbHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    "music.db",
    null,
    SCHEMA_VERSION,
) {
    override fun onCreate(db: SQLiteDatabase) = createSchema(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = resetSchema(db)

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = resetSchema(db)
}

/**
 * Drops every table the file happens to hold, whatever wrote it, and recreates
 * this schema. The cache is disposable, so there is nothing worth migrating.
 */
private fun resetSchema(db: SQLiteDatabase) {
    val tables = ArrayList<String>()
    db.rawQuery(
        "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'",
        null,
    ).use { cursor ->
        while (cursor.moveToNext()) tables += cursor.getString(0)
    }
    tables.forEach { db.execSQL("DROP TABLE IF EXISTS \"$it\"") }
    createSchema(db)
}

private fun createSchema(db: SQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE tracks (
            id TEXT PRIMARY KEY NOT NULL,
            title TEXT NOT NULL,
            artist TEXT NOT NULL,
            artistId TEXT NOT NULL,
            albumId TEXT NOT NULL,
            coverArt TEXT NOT NULL,
            userRating INTEGER NOT NULL,
            durationMs INTEGER NOT NULL,
            playCount INTEGER NOT NULL,
            playDate INTEGER,
            createdAt INTEGER,
            starredAt INTEGER,
            trackNumber INTEGER,
            discNumber INTEGER,
            year INTEGER,
            size INTEGER
        )
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE TABLE albums (
            id TEXT PRIMARY KEY NOT NULL,
            name TEXT NOT NULL,
            artist TEXT NOT NULL,
            artistId TEXT NOT NULL,
            coverArt TEXT NOT NULL,
            userRating INTEGER NOT NULL,
            playCount INTEGER NOT NULL,
            playDate INTEGER,
            createdAt INTEGER,
            starredAt INTEGER,
            songCount INTEGER NOT NULL,
            year INTEGER
        )
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE TABLE artists (
            id TEXT PRIMARY KEY NOT NULL,
            name TEXT NOT NULL,
            coverArt TEXT NOT NULL,
            userRating INTEGER NOT NULL,
            playCount INTEGER NOT NULL,
            playDate INTEGER,
            createdAt INTEGER,
            starredAt INTEGER,
            albumCount INTEGER NOT NULL
        )
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE TABLE playlists (
            id TEXT PRIMARY KEY NOT NULL,
            name TEXT NOT NULL,
            coverArt TEXT NOT NULL,
            songCount INTEGER NOT NULL,
            durationMs INTEGER NOT NULL,
            createdAt INTEGER,
            updatedAt INTEGER,
            ownerName TEXT NOT NULL
        )
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE TABLE playlist_tracks (
            playlistId TEXT NOT NULL,
            position INTEGER NOT NULL,
            trackId TEXT NOT NULL,
            PRIMARY KEY (playlistId, position)
        )
        """.trimIndent(),
    )
    db.execSQL("CREATE INDEX tracks_albumId ON tracks(albumId)")
    db.execSQL("CREATE INDEX albums_artistId ON albums(artistId)")

    // One index per sort column and direction, always carrying the `id` tiebreak
    // the reads append. A page read can then walk the index in order and stop at
    // its slice, instead of sorting the whole table just to drop all but 50 rows.
    for (column in listOf("createdAt", "playDate", "userRating", "starredAt", "playCount")) {
        db.execSQL("CREATE INDEX tracks_${column}_asc ON tracks($column ASC, id ASC)")
        db.execSQL("CREATE INDEX tracks_${column}_desc ON tracks($column DESC, id ASC)")
        db.execSQL("CREATE INDEX albums_${column}_asc ON albums($column ASC, id ASC)")
        db.execSQL("CREATE INDEX albums_${column}_desc ON albums($column DESC, id ASC)")
        db.execSQL("CREATE INDEX artists_${column}_asc ON artists($column ASC, id ASC)")
        db.execSQL("CREATE INDEX artists_${column}_desc ON artists($column DESC, id ASC)")
    }

    // The two fixed orders the detail reads use.
    db.execSQL("CREATE INDEX tracks_album_order ON tracks(albumId, discNumber, trackNumber, id)")
    db.execSQL("CREATE INDEX albums_artist_order ON albums(artistId, year, name)")
}
