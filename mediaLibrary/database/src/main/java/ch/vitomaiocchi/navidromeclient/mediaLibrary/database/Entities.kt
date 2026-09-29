package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import androidx.room.Entity
import androidx.room.PrimaryKey

// Only what the domain types expose is cached: the cache is an offline mirror of
// the contract, not of the wire protocol. Each row carries one column per
// interface SortType, so the library can order a list out of the cache.

@Entity(tableName = "tracks")
internal data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val artistId: String,
    val albumId: String,
    val coverArt: String,
    val userRating: Int,
    val durationMs: Long,
    val playCount: Long,
    val playDate: Long?,
    val createdAt: Long?,
    val starredAt: Long?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val year: Int?,
    val size: Long?,
)

@Entity(tableName = "albums")
internal data class AlbumEntity(
    @PrimaryKey val id: String,
    val name: String,
    val artist: String,
    val artistId: String,
    val coverArt: String,
    val userRating: Int,
    val playCount: Long,
    val playDate: Long?,
    val createdAt: Long?,
    val starredAt: Long?,
    val songCount: Int,
    val year: Int?,
)

@Entity(tableName = "artists")
internal data class ArtistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val coverArt: String,
    val userRating: Int,
    val playCount: Long,
    val playDate: Long?,
    val createdAt: Long?,
    val starredAt: Long?,
    val albumCount: Int,
)

@Entity(tableName = "playlists")
internal data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val coverArt: String,
    val songCount: Int,
    val durationMs: Long,
    val createdAt: Long?,
    val updatedAt: Long?,
    val ownerName: String,
)

// --- Ordering tables. A list is a scope key + an ordered run of membership rows. ---

@Entity(tableName = "track_list_entries", primaryKeys = ["scopeKey", "position"])
internal data class TrackListEntryEntity(
    val scopeKey: String,
    val position: Int,
    val trackId: String,
)

@Entity(tableName = "track_list_meta")
internal data class TrackListMetaEntity(
    @PrimaryKey val scopeKey: String,
    val total: Int,
)

@Entity(tableName = "album_list_entries", primaryKeys = ["scopeKey", "position"])
internal data class AlbumListEntryEntity(
    val scopeKey: String,
    val position: Int,
    val albumId: String,
)

@Entity(tableName = "artist_list_entries", primaryKeys = ["scopeKey", "position"])
internal data class ArtistListEntryEntity(
    val scopeKey: String,
    val position: Int,
    val artistId: String,
)

@Entity(tableName = "artist_album_entries", primaryKeys = ["artistId", "position"])
internal data class ArtistAlbumEntryEntity(
    val artistId: String,
    val position: Int,
    val albumId: String,
)

/**
 * How long a server-sorted scope is. The paging source needs this even for
 * positions it has not cached yet, so the grid can be scrolled into albums that
 * are still on the way instead of stopping at the last fetched page.
 */
@Entity(tableName = "album_list_meta")
internal data class AlbumListMetaEntity(
    @PrimaryKey val scopeKey: String,
    val total: Int,
)

@Entity(tableName = "artist_list_meta")
internal data class ArtistListMetaEntity(
    @PrimaryKey val scopeKey: String,
    val total: Int,
)
