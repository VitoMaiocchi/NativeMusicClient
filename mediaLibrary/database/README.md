# Database - Type III

This is a Type III module. All code in here is AI written and may be rewritten at will.
Every file must carry the Type III header from the top level README and no other comments.
Do not edit this README or any interface.

## What to implement

`SqliteLibraryCache` in `ch.vitomaiocchi.navidromeclient.mediaLibrary.database`.
It implements `LibraryCache` from `:mediaLibrary:interfaces`. Read that interface and the
types `LibTrack`, `LibAlbum`, `LibArtist`, `LibPlaylist`, `ListInfo` and `Change` first.

The constructor is fixed and must not change:

```kotlin
class SqliteLibraryCache(context: Context) : LibraryCache
```

This is a dumb persistent cache. It never sorts, filters or counts lists. It stores what the
library gives it and returns it. It is the reason the app shows content instantly on start and offline.

## Libraries

- Android framework SQLite: `SQLiteOpenHelper`, `SQLiteDatabase`, `SQLiteStatement`.
  Do not use Room (no annotation processor is configured) or any other library.
- kotlinx-coroutines (from `:interfaces`).

## Schema

Database file `library_cache.db`, version 1. It is a cache: on upgrade or downgrade drop all tables and recreate.

```sql
CREATE TABLE track(id TEXT PRIMARY KEY, title TEXT, artist TEXT, artist_id TEXT, album_id TEXT,
  cover_art TEXT, user_rating INTEGER, duration_ms INTEGER, play_count INTEGER, play_date INTEGER,
  created_at INTEGER, starred_at INTEGER, track_number INTEGER, disc_number INTEGER, year INTEGER,
  size INTEGER) WITHOUT ROWID;
CREATE TABLE album(...all LibAlbum fields...) WITHOUT ROWID;
CREATE TABLE artist(...all LibArtist fields...) WITHOUT ROWID;
CREATE TABLE playlist(...all LibPlaylist fields, duration in ms...) WITHOUT ROWID;
CREATE TABLE list_entry(list_key TEXT, pos INTEGER, item_id TEXT, PRIMARY KEY(list_key, pos)) WITHOUT ROWID;
CREATE TABLE list_info(list_key TEXT PRIMARY KEY, total INTEGER, fetched_at INTEGER) WITHOUT ROWID;
```

One column per field. Never store items as JSON blobs.

### List keys

Every `AbstractList` maps to a stable string key. Write an explicit `when` over all variants, do not use `toString()`:

- `TrackList.Album(id)` -> `"t:album:<id>"`
- `TrackList.Playlist(id)` -> `"t:playlist:<id>"`
- `TrackList.Library(sort, order, query)` -> `"t:lib:<sort.name>:<order.name>:<query>"`
- `TrackList.Empty` -> `"t:empty"` (never stored, `listPage` returns all null)
- `AlbumList.Artist(id)` -> `"al:artist:<id>"`
- `AlbumList.Library(...)` -> `"al:lib:..."`, `ArtistList.Library(...)` -> `"ar:lib:..."`
- `PlaylistList` -> `"pl"`

## Behaviour

- `track/album/artist/playlist(id)`: single primary key lookup.
- `tracks(ids)`: one query `WHERE id IN (?, ?, ...)` in chunks of at most 500 ids.
  Return the results in the order of `ids` (build a `HashMap` from the rows), `null` for missing.
- `put*`: upsert (`INSERT OR REPLACE`) in one transaction.
  Before writing, read the existing rows of these ids (same transaction, one `IN` query) and only
  write and announce items that actually differ. Revalidation writes the same data over and over;
  announcing unchanged items makes every screen rebuild for nothing.
- `listPage(list, offset, size)`: one query `WHERE list_key = ? AND pos >= ? AND pos < ?`,
  returns a list of exactly `size` entries, `null` where no row exists. Never return more than
  `total - offset` entries if the total is known.
- `listInfo(list)`: primary key lookup.
- `putListPage(list, offset, ids, total)` in one transaction:
  1. If the stored total differs from `total`, delete all rows of the list outside
     `[offset, offset + ids.size)`.
  2. Delete rows with `pos >= total`.
  3. Upsert the rows `offset + i -> ids[i]`.
  4. Upsert `list_info(total, fetched_at = System.currentTimeMillis())`.
  Announce the list in `changes` only if the total or any id changed. Updating `fetched_at` alone is silent.
- `clearList`: delete the rows and the info of the list, announce the list.
- `replaceStarred(tracks, albums, artists)`: in one transaction set `starred_at = NULL` for every
  item that is starred but not in the sets, and set `starred_at = now` for items in the sets whose
  `starred_at` is `NULL`. Keep existing `starred_at` values. Items that are not cached are ignored.
  Announce exactly the ids whose value changed.
- `setRating(id, rating)` / `setStarred(id, starred)`: update the row in whichever of the
  track/album/artist tables contains the id (`starred = true` sets `starred_at = now` if `NULL`,
  `false` sets `NULL`). Announce the id.
- `changes`: a `MutableSharedFlow<Change>(extraBufferCapacity = 64)` exposed as `Flow`.
  Emit after the transaction committed, with `emit` (the functions are suspend).
  One write call produces at most one `Change`. Never emit an empty `Change`.

## Performance

- The constructor runs on the main thread at app start. It must not open the database.
  Open it lazily on first use from a background thread (`by lazy { helper.writableDatabase }`
  accessed only inside `withContext`).
- Every function runs inside `withContext(Dispatchers.IO)`.
- Call `setWriteAheadLoggingEnabled(true)` on the helper so reads are never blocked by writes.
- All multi row writes in a single transaction (`beginTransactionNonExclusive` / `setTransactionSuccessful` / `endTransaction`).
  Thousands of single inserts without a transaction are 100x slower.
- Inside transactions use a compiled `SQLiteStatement` per statement, bound and executed in a loop.
  Do not build SQL strings per row and do not use `ContentValues` in loops.
- Read with `rawQuery` and read columns by index (`getColumnIndexOrThrow` once per cursor, not per row).
  Always close cursors (`use { }`).
- `listPage` and `tracks` are on the scroll path: they must stay a single indexed query each.
  Never load a whole list or a whole table into memory.
- No in-memory caching here, the library module has its own memory cache.

## Testing

Logic like list key mapping can be unit tested. The database itself is tested only if it can be
done without an emulator; do not add Robolectric.
