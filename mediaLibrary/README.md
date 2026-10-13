# :mediaLibrary — `MediaLibrary` implementation

Implements `interfaces.MediaLibrary`. Read it before touching anything in this
tree.

The module is a Gradle composite of six projects, so no single project has to
know both a wire protocol and a table:

```
:mediaLibrary              public MediaRepository; builds the three collaborators and wires them
:mediaLibrary:interfaces   domain rows (LibTrack/LibAlbum/LibArtist/LibPlaylist) and the three seams
:mediaLibrary:network      RemoteLibrary over Subsonic + Navidrome's native REST API
:mediaLibrary:database     LocalLibrary over a synchronous SQLite cache
:mediaLibrary:library      MediaLibrary over the seams; paging and lazy-list logic
:mediaLibrary:mediaSources MediaSources over Coil (covers) + a stream url (audio)
```

Edges: `:mediaLibrary` sees all five subprojects; `:mediaLibrary:library` sees
`:interfaces` and `:mediaLibrary:interfaces`; `network`, `database` and
`mediaSources` see `:mediaLibrary:interfaces` (and `:interfaces`);
`:mediaLibrary:interfaces` sees only `:interfaces`. `mediaSources` deliberately
does **not** see `:mediaLibrary:network` or `:mediaLibrary:library` - it is handed
the two url builders as plain functions. Nothing outside `:mediaLibrary` can see
the subprojects at all - `:app` gets a `MediaLibrary` and nothing more.

---

## 1. Public surface

```kotlin
class MediaRepository(
    context: Context,
    credentials: BackendCredentials,
) : MediaLibrary

data class BackendCredentials(val baseUrl: String, val username: String, val password: String)
```

`MediaRepository` is the only public class in the tree. It builds
`RemoteMediaLibrary(baseUrl, username, password, salt = SaltStore(context).get())`,
`SqliteLocalLibrary.create(context)` and `CoilMediaSources(context,
remote::coverArtUrl, remote::streamUrl)`, hands all three to `MediaRepositoryImpl`
and delegates every call. Which protocol is spoken, which tables exist, where a
cover comes from and how a page is assembled never leave the subtree.

`SaltStore` persists one per-install Subsonic salt in `SharedPreferences`
(`media_library` / `subsonic_salt`); the password itself is never persisted.

---

## 2. Read strategy

The cache is a read-through fallback, not the source of truth. `MediaRepositoryImpl`
names only the three seams.

- **Cache-first, then revalidate** for whole lists and single rows
  (`getPlaylists`, `artistAlbums`, `track/album/artist/playlist`):

  ```kotlin
  flow {
      emit(read())                  // fast first paint, and the offline answer
      runCatching { refresh() }     // revalidate; failure is silent
      emit(read())
  }.distinctUntilChanged()
  ```

  A single getter fetches into the cache only when the row is absent.

- **Paged lazy lists** (`getTracks`, `getAlbums`, `getArtists`) are a
  `PagedCollection` exposed as `Flow<LazyList<T>>`, with a background refresh
  kicked off in `onStart`. The length is known up front; rows are read a page at
  a time on demand.

- **Search is the other way round**: the server is asked first, and the cache
  answers only when that call fails. Queries shorter than 2 characters return an
  empty list; results are capped at 500. Whatever the server returns is written
  into the cache so the same query can still be answered offline.

- **The cache seam is `suspend`**: `SqliteLocalLibrary` moves its blocking SQLite
  work to `Dispatchers.IO` itself, so the library just calls it.

---

## 3. The three seams

`RemoteLibrary` (`:mediaLibrary:interfaces`) hides which protocol answered:

```kotlin
suspend fun tracksPage/albumsPage/artistsPage(sortType, sortOrder, offset, size): Page<T>
suspend fun playlists(): List<LibPlaylist>
suspend fun track(id): LibTrack?
suspend fun album(id): AlbumDetail      // album + ordered tracks
suspend fun artist(id): ArtistDetail    // artist + ordered albums
suspend fun playlist(id): PlaylistDetail
suspend fun search(query, offset, size): SearchPage
suspend fun setRating(id, rating)
suspend fun setStarred(id, starred)
suspend fun scrobble(id, timestampMillis: Long)
fun coverArtUrl(coverArtId, size): String
fun streamUrl(trackId): String
```

`LocalLibrary` is the cache seam (all `suspend`): `get*`/`track/album/artist/playlist`
reads, `update*` writes (`CONFLICT_REPLACE` semantics - same id updates, new id
inserts), and `updatePlaylistContent(playlist, tracks)` which replaces a
playlist's membership in one transaction. `Page<T>` is `items` plus the server's
own `total` when it told us; `Detail` types pair an entity with its children.

`MediaSources` (`:mediaLibrary:interfaces`) is the third seam, the one the
library uses to turn a row into something drawable or playable:

```kotlin
fun coverArt(track: Track, size: Int): Flow<CoverArt>
fun coverArt(album: Album, size: Int): Flow<CoverArt>
fun coverArt(artist: Artist, size: Int): Flow<CoverArt>
fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt>
fun audioSource(track: Track): AudioSource
```

`MediaRepositoryImpl` forwards `MediaLibrary.coverArt`/`audioSource` straight to
it, so the library logic only ever sees the seam - not Coil, not a url.
`:mediaLibrary:mediaSources` implements it over `CoilMediaSources`, whose two url
builders are supplied by the composition root as `remote::coverArtUrl` and
`remote::streamUrl`; `mediaSources` therefore never depends on `:network` or
`:library`.

---

## 4. Network (`:mediaLibrary:network`)

`RemoteMediaLibrary` routes each call to Subsonic (everything generic) or to
Navidrome's native REST API (only where Subsonic cannot express the query). Which
protocol answered is deliberately not observable past this class.

### 4.1 Subsonic

XML client. Auth is the salted-token scheme (`t=md5(password+salt)`, `s=salt`,
`u`, `v=1.16.1`, `c=musicclient`, `f=xml`); the raw password never appears in a
url. The salt is stable per install, so the urls remain valid cache keys for Coil
and Media3.

| Method | Endpoint |
| --- | --- |
| `getSong` | `getSong` |
| `getAlbum` | `getAlbum` (album + `song` children) |
| `getArtist` | `getArtist` (artist + `album` children) |
| `getPlaylists` / `getPlaylist` | `getPlaylists` / `getPlaylist` (entries) |
| `getStarred2` | `getStarred2`, newest-starred first, returns songs + albums + artists |
| `search3` | `search3` with per-entity counts/offsets |
| `setRating` / `star` / `unstar` | same names |
| `scrobble` | `scrobble` with `time` in **epoch milliseconds**, `submission=true` |
| cover/stream urls | `getCoverArt` / `stream`, synchronous string builders |

Cover-art ids: Subsonic returns a proper `coverArt` id per entity (`mf-`,
`al-`, `ar-`). Navidrome's native DTOs do not, so when a native row is mapped the
id is synthesized as `"mf-"+songId` / `"al-"+albumId` / `"ar-"+artistId`,
consistent with Subsonic.

### 4.2 Navidrome native REST

`Navidrome` is a full REST client. Auth is a JWT from `POST /auth/login`, sent as
`X-Nd-Authorization: Bearer <token>`; the server can rotate it through the
response header, which is captured, and a `401` clears the token and retries
once. Only the sorted+paged collection calls are routed here - Subsonic's
`getAlbumList2`/`getArtists` have no `sortOrder` and are not offset-paginated
with a total.

`GET /api/song`, `/api/album`, `/api/artist` take `_sort`/`_order`/`_start`/`_end`
and return `x-total-count`. Sort mapping:

| `SortType` | song | album | artist |
| --- | --- | --- | --- |
| `RECENTLY_ADDED` | `recently_added` | `recently_added` | `recently_added` |
| `RECENTLY_LISTENED` | `playDate` | `playDate` | `playDate` |
| `TOP_RATED` | `rating` | `averageRating` | `name` (Navidrome has no artist rating) |
| `MOST_PLAYED` | `playCount` | `playCount` | `playCount` |
| `STARRED_DATE` | `starred` | `starred` | `starred` |

`STARRED_DATE` is actually served by Subsonic `getStarred2`, which is already the
starred set (Navidrome `_sort=starred` only orders). `getStarred2` is
newest-first and takes no order parameter, so `ASCENDING` reverses client-side.

### 4.3 Dates

Both protocols carry RFC-3339-ish strings; the cache stores epoch milliseconds so
SQLite can sort them. A value that does not parse is treated as absent rather
than failing a whole page over one bad row (`Timestamps.kt`).

---

## 5. Database (`:mediaLibrary:database`)

A plain synchronous SQLite cache (`MusicCache`), file `music.db`, schema version
2. It only ever stores rows: there is **no table for a list's order or length**,
because every list is derived from the rows with an `ORDER BY`. The cache is
disposable - a schema change drops every table and recreates it, which is also
how it replaces the older Room-backed file of the same name.

Tables: `tracks`, `albums`, `artists`, `playlists`, `playlist_tracks`
(`playlistId`, `position`, `trackId`, PK `(playlistId, position)`), with indexes
on `tracks.albumId` and `albums.artistId`.

`SqliteLocalLibrary` answers with queries:

| Read | Query shape |
| --- | --- |
| `getTracks(Album)` | `WHERE albumId = ? ORDER BY discNumber, trackNumber, id` |
| `getTracks(Playlist)` | join `playlist_tracks`, `ORDER BY position` |
| `getTracks(Library)` | `ORDER BY <sort column> <dir>, id ASC` |
| `getAlbums` / `getArtists` | `ORDER BY <sort column> <dir>, id ASC` |
| `getPlaylists` | `ORDER BY name COLLATE NOCASE` |
| `artistAlbums` | `WHERE artistId = ? ORDER BY year, name COLLATE NOCASE` |
| `search` | `LIKE` over titles/names/artists, `LIMIT 50` per entity |

Sort columns come from fixed maps (never user input) and are interpolated; only
the page is bound. Writes use `CONFLICT_REPLACE`; `updatePlaylistContent` runs
one transaction that replaces the playlist, its tracks and its membership.
Durations are stored as milliseconds because SQLite has no `Duration`.

---

## 6. Paging and lazy lists (`:mediaLibrary:library`)

`MediaRepositoryImpl` is the only file in the package root: it implements
`MediaLibrary` by delegating, and forwards the four `coverArt` overloads and
`audioSource` straight to the `MediaSources` seam. The work lives in sibling
packages, each of which may depend on `interfaces`, `:mediaLibrary:interfaces`
and `util`, never on each other:

| Package | Holds |
| --- | --- |
| `util` | `toApi` mappings |
| `complex` | every read returning `Flow<LazyList<T>>` + its refresh (`paging`, `lazy`, `tracklist`, `search`) |
| `simple` | every read returning rows/lists + its refresh |
| `actions` | `setRating`, `setStarred`, `scrobble` |

`PagedCollection`/`ScopedCollection` mirror a server-sorted collection into the
cache with `PAGE_SIZE = 50`:

- **Reads are cache-first per page.** `window(offset, size)` only calls the server
  for the page-aligned slices it does not already hold, so a read stays
  offline-safe and a cached page never costs a request. A page that fails is
  remembered so scrolling does not retry; it is only an error if nothing cached
  could answer.
- **`refresh()`** re-reads offset 0, replaces the cached head, forgets the pages
  behind it and bumps a version signal. Errors propagate.
- **Bookkeeping lives outside the collection instance.** A collected list and a
  later `refreshAlbums` build different `ScopedCollection`s, so the server total,
  the held pages, the failed pages, the version `StateFlow` and one `Mutex` per
  scope live in `ScopeState`, keyed by scope in `ScopeSignals`.
- **Exposed as a `LazyList`.** `asLazyList` builds a `LambdaLazyList(total())`
  whose `Entry.observe()` reads `window(index, 1)` on first look and whose
  `peek()` returns the value once read. A refresh makes the flow re-emit, so the
  length and the rows follow it.

`TrackListLoader` resolves a `TrackList`:

- `TrackList.Library` is genuinely paged through `tracksPage`.
- `TrackList.Album` and `TrackList.Playlist` come back from a *single* detail
  call, so their first page is the whole list; the cache still answers them row
  by row, which is what makes them readable offline. The playlist detail is held
  across fetch and store so the membership can be written.
- `TrackList.Empty` returns an empty list.

`EagerLazyList` is the in-memory form used by search and for empty results;
`LambdaLazyList` is the on-demand form. Both hand back the same `Entry` for the
same index, so a row's identity is stable.

---

## 7. Mutations

| Method | Local | Remote |
| --- | --- | --- |
| `setRating(trackId, rating)` | write `userRating` first, restore the old row if the call throws | `setRating` |
| `setStarred(id, starred)` | write `starredAt = now`/`null` after the call succeeds | `star`/`unstar` |
| `scrobble(trackId, ts)` | - | `scrobble(id, ts.inWholeMilliseconds)` |

`setRating` is optimistic and rolls back on failure; all three rethrow a failure
to the caller.

---

## 8. Explicit refresh

`refresh`, `refreshAlbums`, `refreshArtists`, `refreshPlaylists` and
`refreshArtistAlbums` force the same network fetch **now** and suspend until it
finishes, so pull-to-refresh holds its indicator for exactly that long. Unlike
the background revalidation, they propagate errors. There is no search overload:
search is not cached as a list, so there is nothing to refresh.

---

## 9. URLs and mapping

`coverArtUrl(coverArtId, size)` and `streamUrl(trackId)` are synchronous string
builders on `RemoteLibrary` (no network) using the salted Subsonic auth, so the
password never appears and the stable salt keeps the urls cacheable. An
empty/unknown `coverArtId` still yields a loadable url - Navidrome returns a
placeholder.

They are consumed by `:mediaLibrary:mediaSources`: `CoilMediaSources` is built
with `remote::coverArtUrl` and `remote::streamUrl`, so the library logic never
handles a url. `coverArt(entity, size)` produces a `Flow<CoverArt>` (`Loading`
then `Ready`/`Missing`) and `audioSource(track)` always returns
`AudioSource.Network(streamUrl(track.id))`.

The `Lib*` domain rows carry more fields than the public rows (play counts,
timestamps, track/disc numbers, sizes). `toApi()` maps them to the smaller
app-facing shape. `:interfaces` types have no nullables, so the wire mappers fill
every field rather than dropping a half-known row:

| Field | Fallback |
| --- | --- |
| `title` | server title, else the path's file name, else `""` |
| `artist` | artist, else album artist, else `""` |
| `artistId` / `albumId` | server value, else `""` |
| `coverArt` | `coverArt` id, else `albumId`, else the entity's own id |
| `userRating` | `0` |
| `duration` | `0` if absent |

`Track.duration` and `Playlist.duration` are seconds on the wire and become
`kotlin.time.Duration` (`/api/song` uses a float; Subsonic uses integers).

---

## 10. Offline / error policy

- **Reads never throw.** Cache-first getters emit the last cached value and
  swallow revalidation failures. Offline, the cached value is the final emission.
- **Search favours the server** but falls back to whatever the cache holds when
  the call fails.
- **`refresh*` throws** - explicit user actions, so failure is reportable.
- **Mutations throw**, after rolling back the local write where there is one.
- Track lists reconstruct from the SQLite rows; a scope that was never loaded
  emits an empty list until connectivity returns.

---

## 11. Live verification log

The server-facing assumptions were exercised against a live Navidrome instance
(`serverVersion 0.63.2 (be10f89c)`, `openSubsonic: true`, Subsonic API `1.16.1`).
Credentials were kept outside the repository.

| Check | Result |
| --- | --- |
| salted-token `ping` (`t=`+`s=`) | ok |
| `getArtists` | ok, `index[].artist[]` with id/name/coverArt/albumCount |
| `getAlbumList2` `newest` / `alphabeticalByName` / `alphabeticalByArtist` / `random` | ok |
| `getAlbumList2` `recently_added` | **failed** - not implemented; use `newest` if ever needed |
| `getSong` / `getAlbum` / `getArtist` | ok; each returns a real `coverArt` id and children |
| `getPlaylists` | ok |
| `search3` | ok for length >= 2; a 1-char query returns empty |
| `getStarred2` | ok; returns `song`, `album`, `artist` lists, newest-starred first |
| `_sort=starred` on `/api/album|artist` | **orders but does not filter**, so `STARRED_DATE` uses `getStarred2` |
| `star`/`unstar` / `setRating` / `scrobble` (`submission=true`) | ok; reflected in `getSong` / `getStarred2` |
| `/api/song`, `/api/album`, `/api/artist` + `_start`/`_end` + `x-total-count` | ok (5565 / 879 / 647) |
| `_end` semantics | exclusive (`_start=0&_end=2` -> 2 rows) |
| unknown `_sort` token | silently ignored, default order, HTTP 200 |
| `_sort=rating` on albums/artists | **ignored**; albums use `averageRating`, artists have none (mapped to `name`) |
| `getCoverArt` with bare / `mf-` / `al-` / `ar-` id | all `image/jpeg` |
| `getCoverArt` with unknown id | HTTP 200 `application/json` placeholder |

All mutations made during verification were reverted; the only lasting effect is
one scrobble on a test track.

---

## 12. Tests

- `:mediaLibrary:database` and `:mediaLibrary` run Robolectric tests against a
  real SQLite cache (`LocalSortTest`, `OfflineTrackListTest`) - the offline,
  sorting and stale-cache paths.
- `:mediaLibrary:library` covers paging/invalidation (`ScopedCollectionTest`).
- `:mediaLibrary:mediaSources` runs `CoilMediaSourcesTest`, 8 Robolectric tests
  of the `CoverLoader` seam: the `Loading`/`Ready`/`Missing` contract, blank ids,
  size clamping, playlist pinning, the per-entity overloads and the audio source.
- `:mediaLibrary:network` has `BackendIntegrationTest`, which talks to a real
  server; credentials are read from Gradle properties so nothing secret is
  committed:

  ```
  ./gradlew :mediaLibrary:network:testDebugUnitTest -Pnd.host=... -Pnd.user=... -Pnd.pass=...
  ```
