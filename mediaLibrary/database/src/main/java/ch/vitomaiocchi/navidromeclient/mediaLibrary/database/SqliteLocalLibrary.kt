package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.LibSearchResult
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
                "SELECT * FROM tracks ORDER BY ${orderColumn(trackList.sortType)} " +
                    "${direction(trackList.sortOrder)}, id ASC LIMIT ? OFFSET ?",
                page,
                ::track,
            )
        }
    }

    override suspend fun getAlbums(
        sortType: SortType,
        sortOrder: SortOrder,
        offset: Int,
        size: Int,
    ): List<LibAlbum> = io {
        if (size <= 0 || offset < 0) return@io emptyList()
        cache.query(
            "SELECT * FROM albums ORDER BY ${orderColumn(sortType)} ${direction(sortOrder)}, " +
                "id ASC LIMIT ? OFFSET ?",
            arrayOf("$size", "$offset"),
            ::album,
        )
    }

    override suspend fun getArtists(
        sortType: SortType,
        sortOrder: SortOrder,
        offset: Int,
        size: Int,
    ): List<LibArtist> = io {
        if (size <= 0 || offset < 0) return@io emptyList()
        cache.query(
            "SELECT * FROM artists ORDER BY ${orderColumn(sortType)} ${direction(sortOrder)}, " +
                "id ASC LIMIT ? OFFSET ?",
            arrayOf("$size", "$offset"),
            ::artist,
        )
    }

    override suspend fun search(query: String, offset: Int, size: Int): List<LibSearchResult> = io {
        if (size <= 0 || offset < 0) return@io emptyList()
        // One page across the four kinds: tracks, then albums, then artists, then
        // playlists, contiguous and in that order, so the count below matches it.
        val like = "%${likeEscape(query)}%"
        val counts = listOf(
            count("SELECT COUNT(*) FROM tracks WHERE title LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\'", arrayOf(like, like)),
            count("SELECT COUNT(*) FROM albums WHERE name LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\'", arrayOf(like, like)),
            count("SELECT COUNT(*) FROM artists WHERE name LIKE ? ESCAPE '\\'", arrayOf(like)),
            count("SELECT COUNT(*) FROM playlists WHERE name LIKE ? ESCAPE '\\'", arrayOf(like)),
        )
        val starts = runningStart(counts)
        val end = offset + size
        val results = ArrayList<LibSearchResult>(size)
        if (end > offset) {
            slice(counts[0], starts[0], offset, end) { limit, skip ->
                cache.query(
                    "SELECT * FROM tracks WHERE title LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\' " +
                        "LIMIT ? OFFSET ?",
                    arrayOf(like, like, "$limit", "$skip"),
                    ::track,
                )
            }.mapTo(results) { LibSearchResult.TrackResult(it.toApi()) }
            slice(counts[1], starts[1], offset, end) { limit, skip ->
                cache.query(
                    "SELECT * FROM albums WHERE name LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\' " +
                        "LIMIT ? OFFSET ?",
                    arrayOf(like, like, "$limit", "$skip"),
                    ::album,
                )
            }.mapTo(results) { LibSearchResult.AlbumResult(it.toApi()) }
            slice(counts[2], starts[2], offset, end) { limit, skip ->
                cache.query(
                    "SELECT * FROM artists WHERE name LIKE ? ESCAPE '\\' LIMIT ? OFFSET ?",
                    arrayOf(like, "$limit", "$skip"),
                    ::artist,
                )
            }.mapTo(results) { LibSearchResult.ArtistResult(it.toApi()) }
            slice(counts[3], starts[3], offset, end) { limit, skip ->
                cache.query(
                    "SELECT * FROM playlists WHERE name LIKE ? ESCAPE '\\' LIMIT ? OFFSET ?",
                    arrayOf(like, "$limit", "$skip"),
                    ::playlist,
                )
            }.mapTo(results) { LibSearchResult.PlaylistResult(it.toApi()) }
        }
        results
    }

    override suspend fun getTracksSize(trackList: TrackList): Int = io {
        when (trackList) {
            TrackList.Empty -> 0
            is TrackList.Album ->
                count("SELECT COUNT(*) FROM tracks WHERE albumId = ?", arrayOf(trackList.albumId))
            is TrackList.Playlist ->
                count("SELECT COUNT(*) FROM playlist_tracks WHERE playlistId = ?", arrayOf(trackList.playlistId))
            is TrackList.Library -> count("SELECT COUNT(*) FROM tracks")
        }
    }

    override suspend fun getAlbumsSize(): Int = io { count("SELECT COUNT(*) FROM albums") }

    override suspend fun getArtistsSize(): Int = io { count("SELECT COUNT(*) FROM artists") }

    override suspend fun getSearchSize(query: String): Int = io {
        val like = "%${likeEscape(query)}%"
        count("SELECT COUNT(*) FROM tracks WHERE title LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\'", arrayOf(like, like)) +
            count("SELECT COUNT(*) FROM albums WHERE name LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\'", arrayOf(like, like)) +
            count("SELECT COUNT(*) FROM artists WHERE name LIKE ? ESCAPE '\\'", arrayOf(like)) +
            count("SELECT COUNT(*) FROM playlists WHERE name LIKE ? ESCAPE '\\'", arrayOf(like))
    }

    override suspend fun getPlaylists(): List<LibPlaylist> = io {
        cache.query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE", null, ::playlist)
    }

    override suspend fun artistAlbums(artistId: String): List<LibAlbum> = io {
        cache.query(
            "SELECT * FROM albums WHERE artistId = ? ORDER BY year, name COLLATE NOCASE",
            arrayOf(artistId),
            ::album,
        )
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

/** The offset each of [counts] starts at, when laid out one after the other. */
private fun runningStart(counts: List<Int>): List<Int> {
    var at = 0
    return counts.map { val start = at; at += it; start }
}

/**
 * The part of a kind's rows that falls in `[offset, end)`, as `(limit, skip)`, or
 * null when the kind lies entirely outside that window. Lets one page span the
 * concatenation of several kinds without reading a whole kind.
 */
private fun <T> slice(count: Int, start: Int, offset: Int, end: Int, read: (limit: Int, skip: Int) -> List<T>): List<T> {
    if (count <= 0 || start >= end || start + count <= offset) return emptyList()
    val from = maxOf(offset, start) - start
    val to = minOf(end, start + count) - start
    return read(to - from, from)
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

// --- Domain -> app-facing rows. The public rows are the smaller, app-facing
// shape; the domain rows never leave the mediaLibrary tree. ---

private fun LibTrack.toApi(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    coverArt = coverArt,
    artistId = artistId,
    albumId = albumId,
    userRating = userRating,
    duration = duration,
    // Nothing tracks on-disk audio yet, so every row is reported as stream-only.
    offline = false,
)

private fun LibAlbum.toApi(): Album = Album(
    id = id,
    name = name,
    artist = artist,
    coverArt = coverArt,
    artistId = artistId,
    userRating = userRating,
)

private fun LibArtist.toApi(): Artist = Artist(id = id, name = name, coverArt = coverArt)

private fun LibPlaylist.toApi(): Playlist = Playlist(
    id = id,
    name = name,
    coverArt = coverArt,
    songCount = songCount,
    duration = duration,
)
