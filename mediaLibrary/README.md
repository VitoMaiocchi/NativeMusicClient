# :mediaLibrary — `MediaLibrary` implementation

Implements `interfaces.MediaLibrary`. This file is the implementation spec: the
network endpoints, the Room schema, the read/write strategy for each method
group, and the rules the code must follow. Read it before touching anything in
this module.

`feature/new-branch` is **not** a reference; it was an experiment and is ignored.
Everything here is designed against the current `:interfaces` declarations.

---

## 1. Scope and boundaries

- This module implements `MediaLibrary` **only**. It does not implement
  `ImageSource` or `Player`, and it must not reference `:imageSource`, `:player`
  or `:ui` (the Gradle graph already forbids it).
- The UI never does network I/O. Everything it reads is a `Flow` from here.
- Everything except search is cached. Metadata goes to Room; the DB is the only
  thing the read path touches synchronously. Network work fills Room.
- Networking lives in `network/subsonic` and `network/navidrome` and is hidden
  behind one internal `BackendAPI`. No DTO or client type leaves this module.
- Single hardcoded account, one server. No account switching, no login UI.

---

## 2. Build configuration

Add to `mediaLibrary/build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)                 // new, for Room
}

dependencies {
    api(project(":interfaces"))             // already there
    implementation(libs.okhttp)             // already there
    implementation(libs.logging.interceptor)
    implementation(libs.ksoup)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.paging.runtime.ktx.v336)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    ksp(libs.androidx.room.compiler)
}
```

Add to `gradle/libs.versions.toml`: the `ksp` plugin (matching Kotlin `2.2.10`),
Room `2.7.x` (so its `paging-common` is compatible with Paging `3.3.6`), and the
four Room libraries. `retrofit` / `converter-kotlinx-serialization` are unused by
this design and can be dropped from this module.

DI is **manual**: `:app` constructs the repository. No Hilt. Room and Paging are
the only frameworks this module uses.

---

## 3. File layout

```
mediaLibrary/src/main/java/ch/vitomaiocchi/navidromeclient/mediaLibrary/
├── MediaRepository.kt              MediaLibrary impl; the only public class
├── BackendCredentials.kt           baseUrl / username / password (data class)
├── backend/
│   ├── BackendAPI.kt               internal interface
│   └── DefaultBackendAPI.kt        composes Subsonic + Navidrome
├── network/
│   ├── subsonic/  Subsonic.kt, SubsonicDtos.kt, SubsonicMappers.kt
│   └── navidrome/ Navidrome.kt, NavidromeDtos.kt, NavidromeMappers.kt
├── local/
│   ├── MusicDatabase.kt
│   ├── entity/    TrackEntity, AlbumEntity, ArtistEntity, PlaylistEntity,
│   │              TrackListEntryEntity, TrackListMetaEntity,
│   │              AlbumListEntryEntity, ArtistListEntryEntity,
│   │              ArtistAlbumEntryEntity, RemoteKeyEntity
│   ├── dao/       TrackDao, AlbumDao, ArtistDao, PlaylistDao,
│   │              TrackListDao, AlbumListDao, ArtistListDao, RemoteKeyDao
│   └── Mappers.kt entity <-> :interfaces types
├── paging/
│   ├── LibraryScope.kt             sealed, stable String key per scope
│   ├── ScopedRemoteMediator.kt     ONE mediator for all paged collections
│   └── SearchPagingSource.kt       network-only
└── tracklist/
    ├── TrackListLoader.kt          page <-> membership bookkeeping
    └── TrackListItemImpl.kt        lazy TrackListItem
```

---

## 4. Entry point

```kotlin
class MediaRepository(
    context: Context,
    credentials: BackendCredentials,
) : MediaLibrary
```

Constructed once by `:app` with `applicationContext` and the `BuildConfig`
credentials. Internally it builds `Subsonic`, `Navidrome`, `DefaultBackendAPI`,
`MusicDatabase` and a private `CoroutineScope(SupervisorJob() + Dispatchers.IO)`
for background revalidation. Nothing else is constructed by callers.

---

## 5. Backend layer

### 5.1 `BackendAPI`

Internal interface; the only thing `MediaRepository` and the paging/tracklist
loaders talk to. It hides which client answered.

```kotlin
internal interface BackendAPI {
    fun coverArtUrl(coverArtId: String, size: Int): String
    fun streamUrl(trackId: String): String

    suspend fun songsPage(sort: SortType, order: SortOrder, offset: Int, size: Int): Page<Track>
    suspend fun albumsPage(sort: SortType, order: SortOrder, offset: Int, size: Int): Page<Album>
    suspend fun artistsPage(sort: SortType, order: SortOrder, offset: Int, size: Int): Page<Artist>

    suspend fun starredTracks(): List<Track>
    suspend fun starredAlbums(): List<Album>

    suspend fun song(id: String): Track?
    suspend fun album(id: String): AlbumDetail?        // album + ordered tracks
    suspend fun artist(id: String): ArtistDetail?      // artist + ordered albums
    suspend fun playlists(): List<Playlist>
    suspend fun playlist(id: String): PlaylistDetail?  // playlist + ordered tracks

    suspend fun search(query: String, offset: Int, size: Int): SearchPage

    suspend fun setRating(trackId: String, rating: Int)
    suspend fun star(trackId: String)
    suspend fun unstar(trackId: String)
    suspend fun scrobble(trackId: String, timestampMillis: Long)   // Subsonic `time` is ms
}
```

`Page<T>` is `items` + nullable `total` (from `x-total-count` when the client
provides it). `Page` paging is offset-based; `_end` is exclusive.

### 5.2 Subsonic (primary)

Extend `network/subsonic/Subsonic.kt` with the endpoints missing today. Navidrome
implements all of them.

| Method | Subsonic endpoint | Notes |
| --- | --- | --- |
| `song(id)` | `getSong` | single `song` element |
| `artist(id)` | `getArtist` | artist + `album` children |
| `album(id)` | `getAlbum` | album + `song` children |
| `playlists()` | `getPlaylists` | |
| `playlist(id)` | `getPlaylist` | entries |
| `starredTracks()` / `starredAlbums()` | `getStarred2` | one call returns `artist`, `album`, `song` lists; parse albums and songs |
| `search` | `search3` | `query`, plus `songCount`/`songOffset`, `albumCount`/`albumOffset`, `artistCount`/`artistOffset` |
| `setRating` | `setRating` | `id`, `rating` |
| `star` / `unstar` | `star` / `unstar` | `id` |
| `scrobble` | `scrobble` | `id`, `time` (**epoch milliseconds**, verified), `submission=true` |
| cover URL | `getCoverArt` | synchronous string, no network |
| stream URL | `stream` | synchronous string, no network |

`getStarred()` today filters to songs; replace it with `getStarred2` and return
the full structure (artists, albums, songs).

**Cover-art ids.** Subsonic returns a proper `coverArt` id for every entity
(`getSong` -> `mf-…`, `getAlbum` -> `al-…`, `getArtist` -> `ar-…`). The
**Navidrome native REST DTOs do not** (`/api/song` exposes only `hasCoverArt`;
`/api/album|artist` expose `smallImageUrl`/`mediumImageUrl`/`largeImageUrl`).
So when a native list row is mapped to `Track`/`Album`/`Artist`, synthesize the
id: `"mf-"+songId`, `"al-"+albumId`, `"ar-"+artistId`. Verified: `getCoverArt`
accepts the bare id, the `mf-`/`al-`/`ar-` id, and even a mismatched prefix, all
returning `image/jpeg`. Because `Track.coverArt`/`Album.coverArt` are plain
strings, keep the prefixed form for consistency with Subsonic.

**Auth — salted token (required).** `Subsonic.url()` currently sends the
plaintext password as `p=`. Replace it with the Subsonic token scheme:

```
s = <salt>                       // stable per install
t = md5(password + salt)         // hex
// drop p=; send t=...&s=...
```

The salt must be **stable across launches**, because these URLs are handed to
Coil and ExoPlayer and become cache keys — a per-request random salt would make
every URL miss the cache forever. Generate one random salt on first use, persist
it in `SharedPreferences` (`media_library` / `subsonic_salt`), and reuse it for
every request. `Subsonic` takes the salt as a constructor parameter; the
repository loads-or-creates it. The result must never contain the raw password.

### 5.3 Navidrome (used where Subsonic cannot express the request)

`network/navidrome/Navidrome.kt` already exposes the native REST list surface
(`GET /api/song?_sort&_order&_start&_end`, `x-total-count`). The same REST
surface exists for `/api/album` and `/api/artist`, with the same query
parameters and the same `x-total-count` header. Add them.

Navidrome is used **only** for the sorted+paged collections, because Subsonic's
`getAlbumList2`/`getArtists` have no `sortOrder` parameter and are not
offset-paginated with a total. It is a capability fallback for exactly the thing
Subsonic does not expose well.

Auth stays as today: bearer login (`/auth/login`), token cached, refreshed on 401.

### 5.4 Which client answers which call

| MediaLibrary call | Primary | Fallback |
| --- | --- | --- |
| library track list (non-starred sorts) | Navidrome `/api/song` | — |
| library track list `STARRED_DATE` | Subsonic `getStarred2` (songs) | Navidrome `/api/song?_sort=starred` |
| `getAlbums` `STARRED_DATE` | Subsonic `getStarred2` (albums) | Navidrome `/api/album?_sort=starred` |
| `getAlbums` other sorts | Navidrome `/api/album` | Subsonic `getAlbumList2` (order dropped) |
| `getArtists` `STARRED_DATE` | Subsonic `getStarred2` (artists) | Navidrome `/api/artist?_sort=starred` |
| `getArtists` other sorts | Navidrome `/api/artist` | Subsonic `getArtists` |
| album / playlist / artist track lists | Subsonic | Navidrome |
| playlists list | Subsonic | Navidrome |
| single entities | Subsonic | Navidrome |
| search | Subsonic `search3` | — |
| mutations | Subsonic | — |
| cover / stream URLs | Subsonic | — |

`getStarred2` has no offset/size; it returns everything at once. That is fine —
a starred list fits in memory and is cached whole.

### 5.5 Sort mapping

`SortType` -> Navidrome `_sort` (`_order=ASC|DESC` from `SortOrder`). **Every
token below was verified against the live server** (Navidrome 0.63.2):

| `SortType` | songs `/api/song` | albums `/api/album` | artists `/api/artist` |
| --- | --- | --- | --- |
| `RECENTLY_ADDED` | `recently_added` | `recently_added` | `recently_added` |
| `RECENTLY_LISTENED` | `playDate` | `playDate` | `playDate` |
| `TOP_RATED` | `rating` | `averageRating` | — (server has no artist rating) |
| `MOST_PLAYED` | `playCount` | `playCount` | `playCount` |
| `STARRED_DATE` | `starred` | `starred` | `starred` |

Findings that shaped this table:

- Unknown `_sort` tokens are **silently ignored** (no error, default order), so a
  wrong token fails quietly. All tokens here were checked by inspecting actual
  field ordering, and each tokens ASC/DESC were confirmed to reverse.
- Albums: the JSON field is `averageRating`; both `rating` and `userRating` are
  ignored by the server, `averageRating` sorts correctly (`5,5,5,5,5,5,4,4`).
- Artists have **no rating** in Navidrome, so `TOP_RATED` has no artist token.
  `MediaLibrary.getArtists(TOP_RATED, …)` falls back to **name order** (the same
  thing the default order already is) rather than erroring. Documented, not a bug.
- `starred` **orders** albums and artists by starred date but does **not
  filter**: `/api/album|artist?_sort=starred` returns the whole collection with
  unstarred rows (`starred: null`) included. `STARRED_DATE` therefore means *the
  starred set* and is served by `getStarred2` for songs, albums **and** artists;
  the native `starred` tokens remain only the documented paged fallback.
- `getStarred2` returns its lists **newest-starred first** and has no order
  parameter, so `SortOrder.ASCENDING` is honored by reversing the list
  client-side (`starredPage`). The starred set is small and fits in memory.
- `_sort=title`/`name` are available but unneeded here (no name sort in
  `SortType`); the default order of `/api/album` and `/api/artist` is name order.

`getStarred2` is used for `getTracks(TrackList.Library(STARRED_DATE, …))`,
`getAlbums(STARRED_DATE)` **and** `getArtists(STARRED_DATE)`. It avoids a login
and returns exactly the starred set; the native `starred` tokens above are the
documented fallback and the source of paging.

---

## 6. Local store (Room)

Room is the metadata cache: cache everything, unbounded. One database,
`MusicDatabase`, version 2.

The cache is disposable: it holds a copy of what the server already has, so
there are no local writes worth migrating. Opening therefore uses a **destructive
fallback** - when the version or the schema identity does not match, the stale
file is dropped and rebuilt empty rather than failing on launch. The version is
bumped whenever an entity changes, because that is what makes Room take that
path; a schema change without a bump would trip the identity check and crash
before the first read.

### 6.1 Entities

```
TrackEntity(id PK, title, artistName, artistId, albumId, coverArt,
            userRating, durationMs,
            addedAt?, playDate?, playCount, starredAt?)       // sort keys

AlbumEntity(id PK, name, artistName, artistId, coverArt, userRating,
            addedAt?, playDate?, playCount, starredAt?)

ArtistEntity(id PK, name, coverArt, starredAt?)

PlaylistEntity(id PK, name, coverArt, songCount, durationMs, changedAt?)

TrackListEntryEntity(scopeKey, position, trackId)   PK(scopeKey, position)
TrackListMetaEntity(scopeKey PK, total)

AlbumListEntryEntity(scopeKey, position, albumId)   PK(scopeKey, position)
ArtistListEntryEntity(scopeKey, position, artistId) PK(scopeKey, position)
ArtistAlbumEntryEntity(artistId, position, albumId) PK(artistId, position)

RemoteKeyEntity(scopeKey PK, nextOffset, endReached)
```

Membership tables store **ordering** (position); entity tables store the
**values**. The same track/album/artist metadata is shared by every scope that
references it, so an entity is never duplicated per list.

### 6.2 Scope keys

| `MediaLibrary` call | `scopeKey` |
| --- | --- |
| `getTracks(TrackList.Library(s,o))` | `libraryTracks:$s:$o` |
| `getTracks(TrackList.Album(id))` | `albumTracks:$id` |
| `getTracks(TrackList.Playlist(id))` | `playlistTracks:$id` |
| `getAlbums(s, o)` | `libraryAlbums:$s:$o` |
| `getArtists(s, o)` | `libraryArtists:$s:$o` |
| `artistAlbums(id)` | `artistAlbums:$id` |
| `getPlaylists()` | `playlists` |

`TrackList.Empty` has no rows.

### 6.3 DAOs

- `observeById(id): Flow<Entity?>` / `getById(id): Entity?` per entity.
- Paged: `paging(scopeKey): PagingSource<Int, X>` joining entry -> entity,
  `ORDER BY position`.
- Membership: `observeEntries(scopeKey)`, `upsertEntries(...)`,
  `replaceEntries(scopeKey, entries)`, `deleteFrom(scopeKey, position)`.
- Meta: `observeTotal(scopeKey)`, `getTotal(scopeKey)`, `setTotal(...)`.
- `observeAll()` / `getAll()` for playlists and artist-albums.

### 6.4 Cache-first + revalidate rule

Every getter follows the same rule:

> Emit what Room has **immediately**, and in the background fetch the same view
> from the network and write it through to Room. Room's invalidation makes the
> updated rows flow to the caller automatically.

"Write-through" always means: upsert the entity rows, then update the scope's
membership rows and total. Never delete before fetching (no visible flicker).

The network refresh runs on first collection (`onStart`) and on `refresh*`. It is
launched on the repository's own scope, so cancelling the caller's collection
does not cancel the write.

Network failures on these background revalidations are **swallowed** — the cached
result is already on screen, so the read path never throws. Only the explicit
`refresh*` methods (section 9) surface errors.

---

## 7. Read paths

### 7.1 Paged collections — `getAlbums`, `getArtists`

`Flow<PagingData<X>>`, backed by a Room `PagingSource` over the membership table
plus the one generic mediator:

```kotlin
Pager(
    config = PagingConfig(pageSize = 50, initialLoadSize = 50, enablePlaceholders = false),
    remoteMediator = ScopedRemoteMediator(scope, backend, db),
) { dao.paging(scope.key) }.flow
```

- `ScopedRemoteMediator` is parametrised by `LibraryScope` (which knows how to
  fetch page N). One class covers every collection.
  - `REFRESH`: fetch offset 0, replace membership `0..n-1`, trim beyond the new
    total, set total + remote key.
  - `APPEND`: fetch the next offset, upsert entities, append membership, advance
    the remote key; end when a page is shorter than the page size.
- `RemoteKeyEntity` keeps the next offset per scope, so paging survives restarts.
- Cache-first: `onStart` fires the scope's network refresh; the Room write
  invalidates the `PagingSource`, which re-emits. Cached rows stay on screen
  while that happens.
- The factory argument must build a **new** `PagingSource` on every call
  (`{ dao.paging(scope.key) }`, never a captured instance). The first
  revalidation invalidates the initial source; Pager then asks for a new
  generation, and handing back the old instance throws
  `IllegalStateException: An instance of PagingSource was re-used when Pager
  expected to create a new instance`, which crashes the process on the paging
  dispatcher. `PagedLibraryInvalidationTest` (`:app`, loopback backend, offline)
  guards this: it fails on the reused-source factory and passes on the current one.
- `SortType`/`SortOrder` only pick the scope key and the backend request; local
  order is always `position`.

### 7.2 Track lists — `getTracks` and lazy `TrackListItem`

`getTracks(trackList)` returns `Flow<List<TrackListItem>>` whose length is the
list's **full length**, even though almost none of the items are loaded.

- The list is emitted from Room: `combine(total, entries) -> List<TrackListItemImpl>`
  of size `total`. Positions with a membership row know their `trackId`; the rest
  are unresolved refs. `total` comes from `TrackListMetaEntity`, or from
  `entries.size` offline before the first successful refresh.
- `TrackListItemImpl` holds `(scopeKey, position)` and implements
  `suspend fun fetch(): Flow<Track?>`:
  1. emit the cached track for its position if present (may be `null`);
  2. if the page containing `position` (`position / 50`) is not loaded, fetch that
     page from the backend, upsert the page's tracks and membership entries at
     their positions, update the total;
  3. emit the resolved track again.
  The flow is `distinctUntilChanged()` so a cached emit followed by an identical
  network emit does not double-render.
- Step 2 is still a read, so it **never throws**: a page the backend cannot serve
  is remembered for that scope, so scrolling past it neither fails the collector
  nor re-requests the same page. The row stays blank until a `refresh` gets
  through, which clears the remembered failures.
- Because step 1 may be `null` and the only emission until a page lands, a caller
  that renders the track must take the **first non-null** emission
  (`first { it != null }`) or keep collecting. Taking the plain first emission
  resolves only the rows whose page is already cached, so a list longer than one
  page shows just that page and the rest stays blank.
- This is why the length is known while the items are not: the first page fetch
  returns the total, and only pages the UI displays are loaded.
- `TrackList.Album(id)` / `TrackList.Playlist(id)` use the same machinery with
  their own scope; `TrackList.Empty` emits an empty list.

The concrete row type is **private to this module**; the interface deliberately
exposes no stable id, and callers only render the `Track` from `fetch()`.

### 7.3 Simple lists — `getPlaylists`, `artistAlbums`

`Flow<List<X>>` from Room, same cache-first + revalidate rule:

- `getPlaylists()`: observe the playlists table ordered by name; revalidate with
  `Subsonic.getPlaylists()`, upsert, and delete playlists no longer present.
- `artistAlbums(artistId)`: observe `ArtistAlbumEntryEntity` joined to albums
  ordered by position; revalidate with `Subsonic.getArtist(artistId)` and replace
  that artist's membership.

### 7.4 Single entities — `track/album/artist/playlist(id)`

Plain `Flow<X?>` from `observeById`, no paging:

```kotlin
fun album(id: String): Flow<Album?> =
    albumDao.observeById(id)
        .onStart { appScope.launch {
            if (albumDao.getById(id) == null) runCatching { refreshAlbum(id) }
        } }
        .map { it?.toDomain() }
```

Fetch-if-missing only when the row is absent (deep link / direct navigation). If
it is already cached the Flow just emits it and no revalidation is forced here; a
list screen that shows it will revalidate it anyway. Presence in Room is treated
as good enough.

### 7.5 Search — `search(query)`

Network-only, never cached, no Room, no mediator:

```kotlin
Pager(PagingConfig(pageSize = 50)) { SearchPagingSource(backend, query) }.flow
```

`SearchPagingSource<Int, SearchResult>` requests page `k` from Subsonic
`search3` at offsets `k * 50` for songs, albums and artists, maps them to
`TrackResult` / `AlbumResult` / `ArtistResult`, and emits them. **No
`PlaylistResult`** — search returns tracks, albums and artists only. The page is
exhausted when all three sub-queries return fewer than 50. Errors propagate to
the paging layer; search is explicitly not offline-capable.

---

## 8. Mutations (track-only, optimistic)

All three write to Room first, then call the backend, and roll back the Room
write if the call throws. `setStarred` and `setRating` operate on **tracks only**
(`setStarred`'s `id` is a track id).

| Method | Room write (first) | Backend |
| --- | --- | --- |
| `setRating(trackId, rating)` | `userRating = rating` (keep old for rollback) | `setRating` |
| `setStarred(trackId, starred)` | `starredAt = now` / `null` | `star(id)` / `unstar(id)` |
| `scrobble(trackId, ts)` | `playCount + 1`, `playDate = ts` (keep old for rollback) | `scrobble(id, ts, submission=true)` |

`ts` (`Duration` since the epoch) is converted to **epoch milliseconds** for the
server (`scrobble`'s `time` parameter is milliseconds — verified live: a
millisecond value produced the expected play, an epoch-second value landed the
play in 1970). The stored `playDate` may stay `Duration`-since-epoch; conversion
happens at the API edge. On failure the old row values are restored and the
exception is rethrown.

---

## 9. Explicit `refresh*` (forced, error-propagating)

Because reads are already cache-first + revalidating, these do not change the
read model — they force the same network fetch **now** and suspend until it
finishes, so a pull-to-refresh holds its indicator for exactly that long.

```kotlin
suspend fun refresh(trackList: TrackList)              // re-reads that list's page(s) from the network
suspend fun refreshAlbums(sortType, sortOrder)         // re-reads offset 0 of that album scope
suspend fun refreshArtists(sortType, sortOrder)        // re-reads offset 0 of that artist scope
suspend fun refreshPlaylists()                         // re-reads all playlists
suspend fun refreshArtistAlbums(artistId)              // re-reads one artist's albums
```

- Each fetches from the network and writes through to Room via the same code path
  as the background revalidation.
- Unlike the background path, these **propagate** network errors (typically
  `IOException`) after writing whatever was fetched.
- No search overload: search is not cached, so there is nothing to refresh.

---

## 10. URLs

```kotlin
fun getImageUrl(coverArtId: String, size: Int): String   // Subsonic.getCoverArtUrl
fun getAudioStreamUrl(trackId: String): String           // Subsonic.getStreamUrl
```

Both are synchronous string builders (no network) and both use the salted-token
auth from 5.2, so the password never appears. The stable salt keeps them
deterministic, so Coil's and Media3's caches work.

Navidrome returns a placeholder when art is missing, so an empty/unknown
`coverArtId` still yields a loadable URL; no branch is needed here.

---

## 11. Mapping and completeness

`:interfaces` types have no nullables, so the wire -> domain mappers fill every
field. Nothing is dropped for missing data (Navidrome's fallback cover and the
sense that a half-known track is still worth showing make dropping the wrong call
for a library catalogue):

| Field | Fallback |
| --- | --- |
| `title` | server title, else the path's file name, else `""` |
| `artist` | artist, else album artist, else `""` |
| `artistId` / `albumId` | server value, else `""` |
| `coverArt` | `coverArt` id, else `albumId`, else the entity's own id |
| `userRating` | `0` |
| `duration` | `0` if absent |

`Album.userRating` -> `0` when absent. **Both `Track.duration` and
`Playlist.duration` are seconds on the wire** and become `kotlin.time.Duration`
via `Duration.seconds(n)` (`/api/song` uses a float, e.g. `2448.0198`; Subsonic
uses integers). Every mapping detail above was checked against the live server.

---

## 12. Offline / error policy

- **Reads never throw.** Cache-first getters emit the last cached value and
  swallow revalidation failures. Offline, the cached value is the final emission.
- **`refresh*` throws.** Explicit user actions; failure is reportable.
- **Mutations throw after rollback.**
- **Search throws** (through the paging layer); it has no cache.
- Offline track lists reconstruct from Room membership. A scope that was never
  loaded emits an empty list until connectivity returns.

---

## 13. Decisions made (flag if wrong)

1. **Cache-first + background revalidate for everything**, applied uniformly.
2. **Lazy `TrackListItem` needs a known length first.** The first page fetch
   returns the total; membership rows exist only for loaded pages, and `fetch()`
   loads the page containing its row. Room stores the total separately.
3. **Navidrome only for sorted+paged collections** (songs/albums/artists), because
   Subsonic cannot express `sortOrder` + offset + total. Everything else is
   Subsonic. `/api/album` and `/api/artist` are the same REST surface as the
   already-working `/api/song`.
4. **`STARRED_DATE` uses Subsonic `getStarred2`** for tracks, albums **and**
   artists: it returns exactly the starred set, whereas Navidrome
   `_sort=starred` only *orders* (it does not filter). `getStarred2` returns
   newest-starred first, so `ASCENDING` is reversed client-side; the native
   `starred` tokens remain the paged fallback.
5. **Stable per-install salt** so salted URLs remain cacheable by Coil/Media3.
6. **Manual DI**, repository constructed by `:app`.
7. **No completeness dropping** — fill defaults instead.
8. ~~`/api/album` and `/api/artist` `_sort` tokens are assumed…~~ **Resolved by the
   live test (section 15).** Verified tokens are in 5.5; the one gap is artist
   `TOP_RATED`, which falls back to name order because Navidrome has no artist
   rating.
9. **`scrobble` `time` is milliseconds**, not seconds (verified; see section 15).
10. **Native list rows have no `coverArt` id**; synthesize `mf-`/`al-`/`ar-` from
    the entity id (verified `getCoverArt` accepts it; see 5.2).

## 14. Rejected approaches

- Store5 or any generic Fetcher/SourceOfTruth library.
- A separate URL-builder abstraction (Subsonic already returns ready URLs).
- `AudioSource` anywhere (audio is `Player`'s concern).
- A cached-vs-remote `ImageSource` variant (Coil owns that).
- Playlist mutation methods (playlists are read-only on mobile).
- Porting the old `feature/new-branch` data layer.

---

## 15. Live verification log

Every assumption marked "verify" was exercised against a live Navidrome instance
(`serverVersion 0.63.2 (be10f89c)`, `openSubsonic: true`, Subsonic API `1.16.1`)
before implementing. Credentials were kept outside the repository and are not
part of this change.

| Check | Result |
| --- | --- |
| salted-token `ping` (`t=`+`s=`) | ok |
| `getArtists` | ok, `index[].artist[]` with id/name/coverArt/albumCount |
| `getAlbumList2` `newest` / `alphabeticalByName` / `alphabeticalByArtist` / `random` | ok |
| `getAlbumList2` `recently_added` | **failed** — not implemented; use `newest` if ever needed |
| `getAlbumList2` `recent` / `frequent` / `starred` | ok (empty: no data) |
| `getSong` / `getAlbum` / `getArtist` | ok; each returns a real `coverArt` id and children |
| `getPlaylists` | ok |
| `search3` | ok for length >= 2; a 1-char query returns empty |
| `getStarred2` | ok; returns `song`, `album`, `artist` lists, newest-starred first |
| `_sort=starred` on `/api/album|artist` | **orders but does not filter** — unstarred rows are returned too, so `STARRED_DATE` uses `getStarred2` |
| `star`/`unstar` on song, album, artist | ok; reflected in `getStarred2` (`starred` = ISO date) |
| `setRating` | ok; `getSong.userRating` updates; songs reflect in `_sort=rating` |
| `scrobble` (`submission=true`) | ok; song gets a play (`playCount`/`playDate`) |
| `/api/song`, `/api/album`, `/api/artist` + `_start`/`_end` + `x-total-count` | ok (5565 / 879 / 647) |
| `_end` semantics | exclusive (`_start=0&_end=2` -> 2 rows) |
| unknown `_sort` token | silently ignored, default order, HTTP 200 |
| `_sort` per entity (ASC/DESC both reverse) | see 5.5 |
| `_sort=rating` on albums/artists | **ignored**; albums use `averageRating`, artists have none |
| `getCoverArt` with bare / `mf-` / `al-` / `ar-` id | all `image/jpeg` |
| `getCoverArt` with unknown id | HTTP 200 `application/json` placeholder |

All mutations made during verification were reverted (`unstar`, `setRating` 0);
the only lasting effect is one scrobble on a test track.
