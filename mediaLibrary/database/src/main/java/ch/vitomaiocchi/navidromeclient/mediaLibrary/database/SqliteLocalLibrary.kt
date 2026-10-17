package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The one [LocalLibrary]: a SQLite cache.
 *
 * It stores rows and answers with queries. A list is only ever a `WHERE` plus an
 * `ORDER BY` over the rows it holds, so there is no second structure to keep in
 * sync with them.
 *
 * The cache is a *fallback*: it holds whatever the network already produced, is
 * read for a fast first paint, and answers alone when the server is unreachable.
 */
class SqliteLocalLibrary(private val cache: MusicCache) : LocalLibrary {

    // --- Reads. Each one walks its sort index with LIMIT/OFFSET, so a page costs
    // the page rather than the whole table. The sizes are counts: cheap to ask. ---

    override suspend fun getTracks(trackList: TrackList, offset: Int, size: Int): List<LibTrack> = io {
        if (size <= 0 || offset < 0) return@io emptyList()
        val page = arrayOf("$size", "$offset")
        when (trackList) {
            TrackList.Empty -> emptyList()

            is TrackList.Album -> cache.query(
                "SELECT * FROM tracks WHERE albumId = ? ORDER BY discNumber, trackNumber, id " +
                    "LIMIT ? OFFSET ?",
                arrayOf(trackList.albumId, *page),
                ::track,
            )

            is TrackList.Playlist -> cache.query(
                "SELECT t.* FROM tracks t INNER JOIN playlist_tracks p ON p.trackId = t.id " +
                    "WHERE p.playlistId = ? ORDER BY p.position LIMIT ? OFFSET ?",
                arrayOf(trackList.playlistId, *page),
                ::track,
            )

            is TrackList.Library -> cache.query(
                "SELECT * FROM tracks ${filter("(title LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\')", trackList.query)} " +
                    "ORDER BY ${orderColumn(trackList.sortType)} " +
                    "${direction(trackList.sortOrder)}, id ASC LIMIT ? OFFSET ?",
                filterArgs(trackList.query, 2) + page,
                ::track,
            )
        }
    }

    override suspend fun getAlbums(albumList: AlbumList, offset: Int, size: Int): List<LibAlbum> = io {
        if (size <= 0 || offset < 0) return@io emptyList()
        val page = arrayOf("$size", "$offset")
        when (albumList) {
            is AlbumList.Artist -> cache.query(
                "SELECT * FROM albums WHERE artistId = ? ORDER BY year, name COLLATE NOCASE " +
                    "LIMIT ? OFFSET ?",
                arrayOf(albumList.artistId, *page),
                ::album,
            )

            is AlbumList.Library -> cache.query(
                "SELECT * FROM albums ${filter("(name LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\')", albumList.query)} " +
                    "ORDER BY ${orderColumn(albumList.sortType)} ${direction(albumList.sortOrder)}, " +
                    "id ASC LIMIT ? OFFSET ?",
                filterArgs(albumList.query, 2) + page,
                ::album,
            )
        }
    }

    override suspend fun getArtists(artistList: ArtistList, offset: Int, size: Int): List<LibArtist> = io {
        if (size <= 0 || offset < 0) return@io emptyList()
        when (artistList) {
            is ArtistList.Library -> cache.query(
                "SELECT * FROM artists ${filter("(name LIKE ? ESCAPE '\\')", artistList.query)} " +
                    "ORDER BY ${orderColumn(artistList.sortType)} ${direction(artistList.sortOrder)}, " +
                    "id ASC LIMIT ? OFFSET ?",
                filterArgs(artistList.query, 1) + arrayOf("$size", "$offset"),
                ::artist,
            )
        }
    }

    override suspend fun getTracksSize(trackList: TrackList): Int = io {
        when (trackList) {
            TrackList.Empty -> 0
            is TrackList.Album ->
                count("SELECT COUNT(*) FROM tracks WHERE albumId = ?", arrayOf(trackList.albumId))
            is TrackList.Playlist ->
                count("SELECT COUNT(*) FROM playlist_tracks WHERE playlistId = ?", arrayOf(trackList.playlistId))
            is TrackList.Library -> count(
                "SELECT COUNT(*) FROM tracks ${filter("(title LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\')", trackList.query)}",
                filterArgs(trackList.query, 2),
            )
        }
    }

    override suspend fun getAlbumsSize(albumList: AlbumList): Int = io {
        when (albumList) {
            is AlbumList.Artist ->
                count("SELECT COUNT(*) FROM albums WHERE artistId = ?", arrayOf(albumList.artistId))
            is AlbumList.Library -> count(
                "SELECT COUNT(*) FROM albums ${filter("(name LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\')", albumList.query)}",
                filterArgs(albumList.query, 2),
            )
        }
    }

    override suspend fun getArtistsSize(artistList: ArtistList): Int = io {
        when (artistList) {
            is ArtistList.Library -> count(
                "SELECT COUNT(*) FROM artists ${filter("(name LIKE ? ESCAPE '\\')", artistList.query)}",
                filterArgs(artistList.query, 1),
            )
        }
    }

    override suspend fun getPlaylists(): List<LibPlaylist> = io {
        cache.query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE", null, ::playlist)
    }

    override suspend fun track(id: String): LibTrack? = io {
        cache.queryFirst("SELECT * FROM tracks WHERE id = ?", arrayOf(id), ::track)
    }

    override suspend fun album(id: String): LibAlbum? = io {
        cache.queryFirst("SELECT * FROM albums WHERE id = ?", arrayOf(id), ::album)
    }

    override suspend fun artist(id: String): LibArtist? = io {
        cache.queryFirst("SELECT * FROM artists WHERE id = ?", arrayOf(id), ::artist)
    }

    override suspend fun playlist(id: String): LibPlaylist? = io {
        cache.queryFirst("SELECT * FROM playlists WHERE id = ?", arrayOf(id), ::playlist)
    }

    // --- Writes ---

    override suspend fun updateTracks(tracks: List<LibTrack>) = io {
        cache.replaceAll("tracks", tracks.map { it.toValues() })
    }

    override suspend fun updateAlbums(albums: List<LibAlbum>) = io {
        cache.replaceAll("albums", albums.map { it.toValues() })
    }

    override suspend fun updateArtists(artists: List<LibArtist>) = io {
        cache.replaceAll("artists", artists.map { it.toValues() })
    }

    override suspend fun updatePlaylists(playlists: List<LibPlaylist>) = io {
        cache.replaceAll("playlists", playlists.map { it.toValues() })
    }

    override suspend fun updatePlaylistContent(playlist: LibPlaylist, tracks: List<LibTrack>) = io {
        cache.transaction { db ->
            db.insertWithOnConflict("playlists", null, playlist.toValues(), SQLiteDatabase.CONFLICT_REPLACE)
            tracks.forEach {
                db.insertWithOnConflict("tracks", null, it.toValues(), SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.delete("playlist_tracks", "playlistId = ?", arrayOf(playlist.id))
            tracks.forEachIndexed { position, track ->
                db.insertWithOnConflict(
                    "playlist_tracks",
                    null,
                    ContentValues().apply {
                        put("playlistId", playlist.id)
                        put("position", position)
                        put("trackId", track.id)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
        }
    }

    /** SQLite is blocking, so every call above hops off the caller's thread here. */
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun count(sql: String, args: Array<String>? = null): Int =
        cache.queryFirst(sql, args) { it.getInt(0) } ?: 0

    companion object {
        fun create(context: Context): SqliteLocalLibrary = SqliteLocalLibrary(MusicCache.open(context))
    }
}

// --- SQL bits. A column or a direction cannot be bound, so they come from fixed
// maps (never from user input) and are interpolated; only the page is bound. ---

private fun orderColumn(sortType: SortType): String = when (sortType) {
    SortType.RECENTLY_ADDED -> "createdAt"
    SortType.RECENTLY_LISTENED -> "playDate"
    SortType.TOP_RATED -> "userRating"
    SortType.STARRED_DATE -> "starredAt"
    SortType.MOST_PLAYED -> "playCount"
}

private fun direction(order: SortOrder): String =
    if (order == SortOrder.ASCENDING) "ASC" else "DESC"

private fun likeEscape(value: String): String =
    value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

/**
 * The `WHERE` clause a list's query adds, or nothing when it is blank: one query
 * matches the rows whose [clause] fields match it. It is a `LIKE` so a partial
 * word finds its rows, and it is wrapped in `%` on both sides so the match can
 * start anywhere in the field - the disk answers with every row that could be
 * meant, and the server, which matches from the start, narrows that answer when
 * it answers.
 */
private fun filter(clause: String, query: String): String =
    if (query.isBlank()) "" else "WHERE $clause"

/** The bound values [filter] needs, one per `?` its clause carries; empty for no query. */
private fun filterArgs(query: String, count: Int): Array<String> =
    if (query.isBlank()) emptyArray() else Array(count) { "%${likeEscape(query)}%" }

// --- Row <-> domain mapping. Durations are stored as milliseconds because SQLite
// has no Duration; timestamps are already epoch millis so they sort in SQL. ---

private fun Cursor.text(column: String): String = getString(getColumnIndexOrThrow(column))

private fun Cursor.number(column: String): Long = getLong(getColumnIndexOrThrow(column))

private fun Cursor.numberOrNull(column: String): Long? =
    getColumnIndexOrThrow(column).let { if (isNull(it)) null else getLong(it) }

private fun Cursor.intOrNull(column: String): Int? =
    getColumnIndexOrThrow(column).let { if (isNull(it)) null else getInt(it) }

private fun Cursor.int(column: String): Int = getInt(getColumnIndexOrThrow(column))

private fun track(cursor: Cursor): LibTrack = LibTrack(
    id = cursor.text("id"),
    title = cursor.text("title"),
    artist = cursor.text("artist"),
    artistId = cursor.text("artistId"),
    albumId = cursor.text("albumId"),
    coverArt = cursor.text("coverArt"),
    userRating = cursor.int("userRating"),
    duration = cursor.number("durationMs").milliseconds,
    playCount = cursor.number("playCount"),
    playDate = cursor.numberOrNull("playDate"),
    createdAt = cursor.numberOrNull("createdAt"),
    starredAt = cursor.numberOrNull("starredAt"),
    trackNumber = cursor.intOrNull("trackNumber"),
    discNumber = cursor.intOrNull("discNumber"),
    year = cursor.intOrNull("year"),
    size = cursor.numberOrNull("size"),
)

private fun album(cursor: Cursor): LibAlbum = LibAlbum(
    id = cursor.text("id"),
    name = cursor.text("name"),
    artist = cursor.text("artist"),
    artistId = cursor.text("artistId"),
    coverArt = cursor.text("coverArt"),
    userRating = cursor.int("userRating"),
    playCount = cursor.number("playCount"),
    playDate = cursor.numberOrNull("playDate"),
    createdAt = cursor.numberOrNull("createdAt"),
    starredAt = cursor.numberOrNull("starredAt"),
    songCount = cursor.int("songCount"),
    year = cursor.intOrNull("year"),
)

private fun artist(cursor: Cursor): LibArtist = LibArtist(
    id = cursor.text("id"),
    name = cursor.text("name"),
    coverArt = cursor.text("coverArt"),
    userRating = cursor.int("userRating"),
    playCount = cursor.number("playCount"),
    playDate = cursor.numberOrNull("playDate"),
    createdAt = cursor.numberOrNull("createdAt"),
    starredAt = cursor.numberOrNull("starredAt"),
    albumCount = cursor.int("albumCount"),
)

private fun playlist(cursor: Cursor): LibPlaylist = LibPlaylist(
    id = cursor.text("id"),
    name = cursor.text("name"),
    coverArt = cursor.text("coverArt"),
    songCount = cursor.int("songCount"),
    duration = cursor.number("durationMs").milliseconds,
    createdAt = cursor.numberOrNull("createdAt"),
    updatedAt = cursor.numberOrNull("updatedAt"),
    ownerName = cursor.text("ownerName"),
)

private fun LibTrack.toValues(): ContentValues = ContentValues().apply {
    put("id", id)
    put("title", title)
    put("artist", artist)
    put("artistId", artistId)
    put("albumId", albumId)
    put("coverArt", coverArt)
    put("userRating", userRating)
    put("durationMs", duration.inWholeMilliseconds)
    put("playCount", playCount)
    put("playDate", playDate)
    put("createdAt", createdAt)
    put("starredAt", starredAt)
    put("trackNumber", trackNumber)
    put("discNumber", discNumber)
    put("year", year)
    put("size", size)
}

private fun LibAlbum.toValues(): ContentValues = ContentValues().apply {
    put("id", id)
    put("name", name)
    put("artist", artist)
    put("artistId", artistId)
    put("coverArt", coverArt)
    put("userRating", userRating)
    put("playCount", playCount)
    put("playDate", playDate)
    put("createdAt", createdAt)
    put("starredAt", starredAt)
    put("songCount", songCount)
    put("year", year)
}

private fun LibArtist.toValues(): ContentValues = ContentValues().apply {
    put("id", id)
    put("name", name)
    put("coverArt", coverArt)
    put("userRating", userRating)
    put("playCount", playCount)
    put("playDate", playDate)
    put("createdAt", createdAt)
    put("starredAt", starredAt)
    put("albumCount", albumCount)
}

private fun LibPlaylist.toValues(): ContentValues = ContentValues().apply {
    put("id", id)
    put("name", name)
    put("coverArt", coverArt)
    put("songCount", songCount)
    put("durationMs", duration.inWholeMilliseconds)
    put("createdAt", createdAt)
    put("updatedAt", updatedAt)
    put("ownerName", ownerName)
}
