package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import android.content.Context
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.CollectionStore
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.TrackListEntry
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The one [LocalLibrary]: Room. Everything above the seam sees domain rows and
 * ordered memberships; nothing above it sees an entity, a DAO or a table.
 */
class RoomLocalLibrary(private val db: MusicDatabase) : LocalLibrary {

    // --- Single rows ---

    override fun observeTrack(id: String): Flow<LibTrack?> =
        db.trackDao().observe(id).map { it?.toDomain() }

    override fun observeAlbum(id: String): Flow<LibAlbum?> =
        db.albumDao().observe(id).map { it?.toDomain() }

    override fun observeArtist(id: String): Flow<LibArtist?> =
        db.artistDao().observe(id).map { it?.toDomain() }

    override fun observePlaylist(id: String): Flow<LibPlaylist?> =
        db.playlistDao().observe(id).map { it?.toDomain() }

    override fun observePlaylists(): Flow<List<LibPlaylist>> =
        db.playlistDao().observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeArtistAlbums(artistId: String): Flow<List<LibAlbum>> =
        db.artistAlbumDao().observe(artistId).map { list -> list.map { it.toDomain() } }

    override suspend fun track(id: String): LibTrack? = db.trackDao().get(id)?.toDomain()

    override suspend fun album(id: String): LibAlbum? = db.albumDao().get(id)?.toDomain()

    override suspend fun artist(id: String): LibArtist? = db.artistDao().get(id)?.toDomain()

    override suspend fun playlist(id: String): LibPlaylist? = db.playlistDao().get(id)?.toDomain()

    // --- Writes ---

    override suspend fun putTracks(items: List<LibTrack>) {
        if (items.isNotEmpty()) db.trackDao().upsert(items.map { it.toEntity() })
    }

    override suspend fun putAlbums(items: List<LibAlbum>) {
        if (items.isNotEmpty()) db.albumDao().upsert(items.map { it.toEntity() })
    }

    override suspend fun putArtists(items: List<LibArtist>) {
        if (items.isNotEmpty()) db.artistDao().upsert(items.map { it.toEntity() })
    }

    override suspend fun putPlaylists(items: List<LibPlaylist>) {
        if (items.isNotEmpty()) db.playlistDao().upsert(items.map { it.toEntity() })
    }

    override suspend fun replacePlaylists(items: List<LibPlaylist>) {
        val entities = items.map { it.toEntity() }
        db.playlistDao().upsert(entities)
        // An empty response must not wipe the cache: `NOT IN ()` is not valid SQL.
        if (entities.isNotEmpty()) db.playlistDao().deleteMissing(entities.map { it.id })
    }

    override suspend fun putArtistDetail(artistId: String, artist: LibArtist, albums: List<LibAlbum>) =
        db.withTransaction {
            db.artistDao().upsert(listOf(artist.toEntity()))
            db.albumDao().upsert(albums.map { it.toEntity() })
            db.artistAlbumDao().clear(artistId)
            db.artistAlbumDao().upsert(
                albums.mapIndexed { i, album -> ArtistAlbumEntryEntity(artistId, i, album.id) },
            )
        }

    override suspend fun setTrackRating(id: String, rating: Int) =
        db.trackDao().updateRating(id, rating)

    // --- Paged collections ---

    override fun albumStore(): CollectionStore<LibAlbum> = AlbumCollectionStore(db)

    override fun artistStore(): CollectionStore<LibArtist> = ArtistCollectionStore(db)

    // --- Offline sort, covering every SortType ---

    override suspend fun sortedTracks(
        sortType: SortType,
        sortOrder: SortOrder,
        offset: Int,
        limit: Int,
    ): List<LibTrack> = db.trackDao()
        .sorted(sortQuery("tracks", trackSortColumn(sortType), sortOrder, offset, limit))
        .map { it.toDomain() }

    override suspend fun sortedAlbums(
        sortType: SortType,
        sortOrder: SortOrder,
        offset: Int,
        limit: Int,
    ): List<LibAlbum> = db.albumDao()
        .sorted(sortQuery("albums", albumSortColumn(sortType), sortOrder, offset, limit))
        .map { it.toDomain() }

    override suspend fun sortedArtists(
        sortType: SortType,
        sortOrder: SortOrder,
        offset: Int,
        limit: Int,
    ): List<LibArtist> = db.artistDao()
        .sorted(sortQuery("artists", artistSortColumn(sortType), sortOrder, offset, limit))
        .map { it.toDomain() }

    // --- Tracklist scopes ---

    override fun observeTrackListMeta(scopeKey: String): Flow<Int?> =
        db.trackListDao().observeMeta(scopeKey).map { it?.total }

    override fun observeTrackListEntries(scopeKey: String): Flow<List<TrackListEntry>> =
        db.trackListDao().observeEntries(scopeKey)
            .map { entries -> entries.map { TrackListEntry(it.position, it.trackId) } }

    override suspend fun trackIdAt(scopeKey: String, position: Int): String? =
        db.trackListDao().trackIdAt(scopeKey, position)

    override suspend fun saveTrackListPage(
        scopeKey: String,
        offset: Int,
        tracks: List<LibTrack>,
        serverTotal: Int?,
        replace: Boolean,
    ) = db.withTransaction {
        if (tracks.isNotEmpty()) db.trackDao().upsert(tracks.map { it.toEntity() })
        if (replace) db.trackListDao().deleteEntriesFrom(scopeKey, offset + tracks.size)
        if (tracks.isNotEmpty()) {
            db.trackListDao().upsertEntries(
                tracks.mapIndexed { i, track -> TrackListEntryEntity(scopeKey, offset + i, track.id) },
            )
        }
        val total = serverTotal
            ?: maxOf(db.trackListDao().meta(scopeKey)?.total ?: 0, offset + tracks.size)
        db.trackListDao().setMeta(TrackListMetaEntity(scopeKey, total))
    }

    companion object {
        fun create(context: Context): RoomLocalLibrary =
            RoomLocalLibrary(MusicDatabase.build(context))
    }
}

private class AlbumCollectionStore(private val db: MusicDatabase) : CollectionStore<LibAlbum> {
    override suspend fun slice(scopeKey: String, offset: Int, size: Int): List<LibAlbum> =
        db.albumDao().slice(scopeKey, offset, size).map { it.toDomain() }

    override suspend fun cachedCount(scopeKey: String, from: Int, to: Int): Int =
        db.albumDao().countEntriesIn(scopeKey, from, to)

    override suspend fun total(scopeKey: String): Int? = db.albumListDao().total(scopeKey)

    override suspend fun setTotal(scopeKey: String, total: Int) =
        db.albumListDao().setTotal(AlbumListMetaEntity(scopeKey, total))

    override suspend fun write(scopeKey: String, offset: Int, items: List<LibAlbum>) = db.withTransaction {
        db.albumDao().upsert(items.map { it.toEntity() })
        db.albumListDao().upsert(
            items.mapIndexed { i, album -> AlbumListEntryEntity(scopeKey, offset + i, album.id) },
        )
    }

    override suspend fun replace(scopeKey: String, items: List<LibAlbum>) = db.withTransaction {
        if (items.isNotEmpty()) db.albumDao().upsert(items.map { it.toEntity() })
        db.albumListDao().deleteFrom(scopeKey, items.size)
        db.albumListDao().upsert(
            items.mapIndexed { i, album -> AlbumListEntryEntity(scopeKey, i, album.id) },
        )
    }
}

private class ArtistCollectionStore(private val db: MusicDatabase) : CollectionStore<LibArtist> {
    override suspend fun slice(scopeKey: String, offset: Int, size: Int): List<LibArtist> =
        db.artistDao().slice(scopeKey, offset, size).map { it.toDomain() }

    override suspend fun cachedCount(scopeKey: String, from: Int, to: Int): Int =
        db.artistDao().countEntriesIn(scopeKey, from, to)

    override suspend fun total(scopeKey: String): Int? = db.artistListDao().total(scopeKey)

    override suspend fun setTotal(scopeKey: String, total: Int) =
        db.artistListDao().setTotal(ArtistListMetaEntity(scopeKey, total))

    override suspend fun write(scopeKey: String, offset: Int, items: List<LibArtist>) = db.withTransaction {
        db.artistDao().upsert(items.map { it.toEntity() })
        db.artistListDao().upsert(
            items.mapIndexed { i, artist -> ArtistListEntryEntity(scopeKey, offset + i, artist.id) },
        )
    }

    override suspend fun replace(scopeKey: String, items: List<LibArtist>) = db.withTransaction {
        if (items.isNotEmpty()) db.artistDao().upsert(items.map { it.toEntity() })
        db.artistListDao().deleteFrom(scopeKey, items.size)
        db.artistListDao().upsert(
            items.mapIndexed { i, artist -> ArtistListEntryEntity(scopeKey, i, artist.id) },
        )
    }
}

// SQL cannot bind a column or a direction, so they are chosen from fixed maps
// (never from user input) and interpolated; only the page bounds are bound.

private fun sortQuery(
    table: String,
    column: String,
    order: SortOrder,
    offset: Int,
    limit: Int,
): SupportSQLiteQuery {
    val direction = if (order == SortOrder.ASCENDING) "ASC" else "DESC"
    return SimpleSQLiteQuery(
        "SELECT * FROM $table ORDER BY $column $direction, id ASC LIMIT ? OFFSET ?",
        arrayOf(limit, offset),
    )
}

private fun trackSortColumn(sortType: SortType): String = when (sortType) {
    SortType.RECENTLY_ADDED -> "createdAt"
    SortType.RECENTLY_LISTENED -> "playDate"
    SortType.TOP_RATED -> "userRating"
    SortType.STARRED_DATE -> "starredAt"
    SortType.MOST_PLAYED -> "playCount"
}

private fun albumSortColumn(sortType: SortType): String = when (sortType) {
    SortType.RECENTLY_ADDED -> "createdAt"
    SortType.RECENTLY_LISTENED -> "playDate"
    SortType.TOP_RATED -> "userRating"
    SortType.STARRED_DATE -> "starredAt"
    SortType.MOST_PLAYED -> "playCount"
}

private fun artistSortColumn(sortType: SortType): String = when (sortType) {
    SortType.RECENTLY_ADDED -> "createdAt"
    SortType.RECENTLY_LISTENED -> "playDate"
    SortType.TOP_RATED -> "userRating"
    SortType.STARRED_DATE -> "starredAt"
    SortType.MOST_PLAYED -> "playCount"
}
