package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
internal interface TrackDao {
    @Query("SELECT * FROM tracks WHERE id = :id")
    fun observe(id: String): Flow<TrackEntity?>

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun get(id: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<TrackEntity>)

    @Query("UPDATE tracks SET userRating = :rating WHERE id = :id")
    suspend fun updateRating(id: String, rating: Int)

    /** Runs a caller-built `ORDER BY` over the cache; see `RoomLocalLibrary`. */
    @RawQuery
    suspend fun sorted(query: SupportSQLiteQuery): List<TrackEntity>
}

@Dao
internal interface AlbumDao {
    @Query("SELECT * FROM albums WHERE id = :id")
    fun observe(id: String): Flow<AlbumEntity?>

    @Query("SELECT * FROM albums WHERE id = :id")
    suspend fun get(id: String): AlbumEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<AlbumEntity>)

    @Query(
        "SELECT a.* FROM albums a INNER JOIN album_list_entries e ON a.id = e.albumId " +
                "WHERE e.scopeKey = :scopeKey ORDER BY e.position LIMIT :limit OFFSET :offset",
    )
    suspend fun slice(scopeKey: String, offset: Int, limit: Int): List<AlbumEntity>

    @Query(
        "SELECT COUNT(*) FROM album_list_entries " +
                "WHERE scopeKey = :scopeKey AND position >= :from AND position < :to",
    )
    suspend fun countEntriesIn(scopeKey: String, from: Int, to: Int): Int

    @RawQuery
    suspend fun sorted(query: SupportSQLiteQuery): List<AlbumEntity>
}

@Dao
internal interface ArtistDao {
    @Query("SELECT * FROM artists WHERE id = :id")
    fun observe(id: String): Flow<ArtistEntity?>

    @Query("SELECT * FROM artists WHERE id = :id")
    suspend fun get(id: String): ArtistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<ArtistEntity>)

    @Query(
        "SELECT a.* FROM artists a INNER JOIN artist_list_entries e ON a.id = e.artistId " +
                "WHERE e.scopeKey = :scopeKey ORDER BY e.position LIMIT :limit OFFSET :offset",
    )
    suspend fun slice(scopeKey: String, offset: Int, limit: Int): List<ArtistEntity>

    @Query(
        "SELECT COUNT(*) FROM artist_list_entries " +
                "WHERE scopeKey = :scopeKey AND position >= :from AND position < :to",
    )
    suspend fun countEntriesIn(scopeKey: String, from: Int, to: Int): Int

    @RawQuery
    suspend fun sorted(query: SupportSQLiteQuery): List<ArtistEntity>
}

@Dao
internal interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun observe(id: String): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun get(id: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<PlaylistEntity>)

    @Query("DELETE FROM playlists WHERE id NOT IN (:ids)")
    suspend fun deleteMissing(ids: List<String>)
}

@Dao
internal interface TrackListDao {
    @Query("SELECT * FROM track_list_entries WHERE scopeKey = :scopeKey ORDER BY position")
    fun observeEntries(scopeKey: String): Flow<List<TrackListEntryEntity>>

    @Query("SELECT trackId FROM track_list_entries WHERE scopeKey = :scopeKey AND position = :position")
    suspend fun trackIdAt(scopeKey: String, position: Int): String?

    @Query("SELECT * FROM track_list_meta WHERE scopeKey = :scopeKey")
    fun observeMeta(scopeKey: String): Flow<TrackListMetaEntity?>

    @Query("SELECT * FROM track_list_meta WHERE scopeKey = :scopeKey")
    suspend fun meta(scopeKey: String): TrackListMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntries(items: List<TrackListEntryEntity>)

    @Query("DELETE FROM track_list_entries WHERE scopeKey = :scopeKey AND position >= :from")
    suspend fun deleteEntriesFrom(scopeKey: String, from: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setMeta(meta: TrackListMetaEntity)
}

@Dao
internal interface AlbumListDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<AlbumListEntryEntity>)

    @Query("DELETE FROM album_list_entries WHERE scopeKey = :scopeKey AND position >= :from")
    suspend fun deleteFrom(scopeKey: String, from: Int)

    @Query("SELECT total FROM album_list_meta WHERE scopeKey = :scopeKey")
    suspend fun total(scopeKey: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setTotal(meta: AlbumListMetaEntity)
}

@Dao
internal interface ArtistListDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<ArtistListEntryEntity>)

    @Query("DELETE FROM artist_list_entries WHERE scopeKey = :scopeKey AND position >= :from")
    suspend fun deleteFrom(scopeKey: String, from: Int)

    @Query("SELECT total FROM artist_list_meta WHERE scopeKey = :scopeKey")
    suspend fun total(scopeKey: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setTotal(meta: ArtistListMetaEntity)
}

@Dao
internal interface ArtistAlbumDao {
    @Query(
        "SELECT a.* FROM albums a INNER JOIN artist_album_entries e ON a.id = e.albumId " +
                "WHERE e.artistId = :artistId ORDER BY e.position",
    )
    fun observe(artistId: String): Flow<List<AlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<ArtistAlbumEntryEntity>)

    @Query("DELETE FROM artist_album_entries WHERE artistId = :artistId")
    suspend fun clear(artistId: String)
}
