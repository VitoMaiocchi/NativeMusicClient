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

Every read is one request named by its argument - a whole list by an
`AbstractList` variant, a single row by an id - and is answered the same way
whatever it is:

- **Disk and wire are asked together.** On a miss both the `LocalLibrary` and the
  `RemoteLibrary` call are dispatched at once. The disk answer lands first and is
  emitted, so the first paint is fast and works offline; the server's answer then
  replaces it only when it differs, and is written through to disk.

  ```kotlin
  fun flow() = flow {
      fill()                                                  // disk and wire, at once
      emitAll(cell.map { it.items }.distinctUntilChanged())   // disk first, then wire
  }
  ```

  A single getter asks the wire only when it is read; the fill itself is shared,
  so a second reader of the same request joins it rather than repeating it.

- **Paged lists** (`TrackList.Library` and the `Library` album/artist lists) are a
  `PagedMemory` exposed as `Flow<LazyList<T>>`, with a background refresh kicked
  off in `onStart`. The length is known up front; rows are read a page at a time
  on demand, and a page is filled from disk and wire at the same time.

- **Search is not a separate read**: the query is part of the list's name, so a
  search is a `Library` list and behaves exactly like one - disk first, then the
  wire. Two queries never share a cached page because the query is part of the
  cache key. The disk matches the query as a `LIKE '%query%'` over the entity's
  display fields; the wire matches it as a case-insensitive prefix (see 4.2).

- **Playlists are a whole list**, not a paged one: a `SimpleMemory` holding every
  row, filled the same way. A playlist's entries are a `TrackList.Playlist` and
  are paged like any other tracklist, though the wire answers them in one detail
  call.

- **The cache seam is `suspend`**: `SqliteLocalLibrary` moves its blocking SQLite
  work to `Dispatchers.IO` itself, so the library just calls it.

---

## 3. The three seams

`RemoteLibrary` (`:mediaLibrary:interfaces`) hides which protocol answered:

```kotlin
suspend fun tracksPage/albumsPage/artistsPage(
    sortType, sortOrder, query, offset, size,
): Page<T>                                // the query is the page's one filter
suspend fun playlists(): List<LibPlaylist>
suspend fun track(id): LibTrack?
suspend fun album(id): AlbumDetail        // album + ordered tracks
suspend fun artist(id): ArtistDetail      // artist + ordered albums
suspend fun playlist(id): PlaylistDetail
suspend fun ping()
suspend fun setRating(id, rating)
suspend fun setStarred(id, starred)
suspend fun scrobble(id, timestampMillis: Long)
fun coverArtUrl(coverArtId, size): String
fun streamUrl(trackId): String
```

`LocalLibrary` is the cache seam (all `suspend`): `getTracks(trackList, …)`,
`getAlbums(albumList, …)`, `getArtists(artistList, …)` and their sizes, the
single-row `track/album/artist/playlist`, `getPlaylists()`, and the `update*`
writes (`CONFLICT_REPLACE` semantics - same id updates, new id inserts), plus
`updatePlaylistContent(playlist, tracks)` which replaces a playlist's membership
in one transaction. The list arguments are the public `AbstractList` variants, so
the query reaches the SQL where it belongs; `Page<T>` is `items` plus the
server's own `total` when it told us, and the `Detail` types pair an entity with
its children.

`MediaSources` (`:mediaLibrary:interfaces`) is the third seam, the one the
library uses to turn a row into something drawable or playable:

```kotlin
fun coverArt(item: MediaItem, size: Int): Flow<CoverArt>
fun audioSource(track: Track): AudioSource
```

The whole entity is handed over, not just its cover id: the kind is part of what
the cover is (a playlist cover is minted per request and pinned to one size).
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
and return `x-total-count`. Any non-underscore parameter is a filter: fields
ending in `id` match exactly, everything else is a case-insensitive `LIKE
'value%'`. A list's query is sent as that filter on the entity's own display
field - `title` for songs, `name` for albums and artists - so a search is one
filtered page of the same sorted collection, not a separate endpoint. Sort
mapping:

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
It takes no filter either, so on that path the list's query is matched here, with
the same case-insensitive prefix the native filter would use.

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
| `getTracks(Library)` | optional `WHERE title LIKE ? OR artist LIKE ?`, then `ORDER BY <sort column> <dir>, id ASC` |
| `getAlbums(Library)` / `getArtists(Library)` | optional `WHERE name LIKE ?` / `WHERE name LIKE ? OR artist LIKE ?`, then `ORDER BY <sort column> <dir>, id ASC` |
| `getAlbums(Artist)` | `WHERE artistId = ? ORDER BY year, name COLLATE NOCASE` |
| `getPlaylists` | `ORDER BY name COLLATE NOCASE` |

A list's query is a `LIKE` wrapped in `%` on both sides, so a partial word
finds its rows and the match can start anywhere; the disk therefore answers with
every row that could be meant, and the server - which matches from the start -
narrows that answer when it answers. An empty or blank query adds no `WHERE` at
all. `getTracksSize`/`getAlbumsSize`/`getArtistsSize` apply the same filter to
their `COUNT(*)`, so a filtered list's length is the filtered length. There is no
playlist query: `PlaylistList` carries none.

Sort columns come from fixed maps (never user input) and are interpolated; only
the page and the query values are bound. Writes use `CONFLICT_REPLACE`;
`updatePlaylistContent` runs one transaction that replaces the playlist, its
tracks and its membership. Durations are stored as milliseconds because SQLite
has no `Duration`.

---

## 6. Paging and lazy lists (`:mediaLibrary:library`)

`MediaRepositoryImpl` is the only file in the package root: it implements
`MediaLibrary` by delegating, maps each `AbstractList` to the half that answers
it, and forwards `coverArt`/`audioSource` straight to the `MediaSources` seam.
The work lives in sibling packages, each of which may depend on `interfaces`,
`:mediaLibrary:interfaces` and `util`, never on each other:

| Package | Holds |
| --- | --- |
| `util` | `toApi` mappings, `Page`/`RemotePage`, connectivity |
| `cache` | `MemoryCache`, `PagedMemory`, `SimpleMemory` - one memory per request |
| `complex` | every read returning `Flow<LazyList<T>>` + its refresh (`paging`, `lazy`, `tracklist`) |
| `simple` | a single row by id - the request whose kind the id does not name |
| `actions` | `setRating`, `setStarred`, `scrobble` |

`MemoryCache` is keyed by the request's name - `"library:<sort>:<dir>:<query>"`,
`"album-row:<id>"`, `"playlists"` - so the state outlives the per-read objects
built to name it and two readers of the same request share one dispatch. There
are two shapes:

- **`PagedMemory<T>`** (`PAGE_SIZE = 50`) for anything that can be paged:
  - **Reads are cache-first per page.** `read(offset, size)` fetches only the
    pages that are not confirmed by the wire, dispatching the disk and the wire
    for a page at the same time. Whichever answers first fills the slot; the
    server's answer replaces a differing local page and is written through,
    while an identical one is left alone. A page that failed is remembered so
    scrolling does not retry; an offline read hands back what the disk holds.
  - **`refresh()`** re-reads offset 0. When the head is unchanged the pages
    below it survive and nothing is re-emitted, so re-entering a warm screen
    costs one call; only a head that moved drops the pages behind it and bumps
    the version signal. An unanswered call (offline) is a non-event. A `detail`
    source - an album's tracklist, a playlist's entries - is re-read in full, so
    a change below its first page is seen there too.
  - **Exposed as a `LazyList`.** `asLazyList` builds a `LambdaLazyList(total())`
    whose `Entry.observe()` reads the page its index sits in on first look and
    whose `peek()` returns the value once read. A refresh makes the flow
    re-emit, so the length and the rows follow it.

- **`SimpleMemory<T>`** for a whole list or a single row: one `Page` holding
  every row. The disk answer lands first and fills the cell; the server's answer
  replaces it only when it differs and is written through. A second reader joins
  the fill already running instead of repeating it. `onRemote` runs whenever the
  wire answered, whether or not the row changed, so the rest of a detail payload
  reaches disk even when the row a list screen cached still agrees with the
  server.

`onRemote` is what carries the child half of a detail call: `Simple.album` and
`Simple.artist` cache the row but write the tracklist/albums straight to disk,
and `Complex.albumsMemory(AlbumList.Artist)` does the same with the artist row.

`Complex` maps each list variant to its memory:

- `TrackList.Library` and the `Library` album/artist lists are genuinely paged
  through `tracksPage`/`albumsPage`/`artistsPage`, query included in the key.
- `TrackList.Album` and `TrackList.Playlist` come back from a *single* detail
  call, so their first page is the whole list; the cache still answers them row
  by row, which is what makes them readable offline. The playlist detail is held
  across fetch and store so the membership can be written.
- `AlbumList.Artist` is a single artist detail call filed page by page.
- `TrackList.Empty` returns an empty list.
- `PlaylistList` is a whole list, held in a `SimpleMemory` and handed out as an
  `EagerLazyList`.

`Simple.item(id)` resolves which kind an id names. The four kinds share one id
namespace and the caller's type parameter is not visible inside, so the disk is
asked first - a row lives in exactly one table. When no table holds it, the wire
settles it, by asking each kind's memory in turn for its own answer. That lookup
is the same call that fills the cache and writes the detail through, so it costs
nothing extra; an id no kind knows reads as `null`.

`EagerLazyList` is the in-memory form used for a playlist list and for empty
results; `LambdaLazyList` is the on-demand form. Both hand back the same `Entry`
for the same index, so a row's identity is stable.

---

## 7. Mutations

| Method | Local | Remote |
| --- | --- | --- |
| `setRating(item, rating)` | write `userRating` first, restore the old track row if the call throws | `setRating(item.id, rating)` |
| `setStarred(item, starred)` | write `starredAt = now`/`null` after the call succeeds | `star`/`unstar` |
| `scrobble(track, ts)` | - | `scrobble(track.id, ts.inWholeMilliseconds)` |

`setRating` is optimistic and rolls back on failure; all three rethrow a failure
to the caller. The public methods name the row (`MediaItem`, or a `Track` for a
scrobble); the seams are still addressed by id, so the action only unwraps it.

---

## 8. Explicit refresh

`refresh(list)` takes the same list `getList` does and re-reads it **now**, in
the background: the call returns immediately and the list's flow emits the new
answer when it lands. It covers every list - a track list, an artist's albums,
the playlists - because the argument names the request. Since the caller does
not wait, a failure cannot be reported to it; a refresh the server could not
answer is a non-event and the cache stands. A reader observes the result through
its flow (or the cache), not through a return value. Search is a list, so it is
refreshed the same way; there is no separate search overload.

---

## 9. URLs and mapping

`coverArtUrl(coverArtId, size)` and `streamUrl(trackId)` are synchronous string
builders on `RemoteLibrary` (no network) using the salted Subsonic auth, so the
password never appears and the stable salt keeps the urls cacheable. An
empty/unknown `coverArtId` still yields a loadable url - Navidrome returns a
placeholder.

They are consumed by `:mediaLibrary:mediaSources`: `CoilMediaSources` is built
with `remote::coverArtUrl` and `remote::streamUrl`, so the library logic never
handles a url. `coverArt(item, size)` produces a `Flow<CoverArt>` (`Loading`
then `Ready`/`Missing`) and `audioSource(track)` always returns
`AudioSource.Network(streamUrl(track.id))`. A playlist is the one item whose
size is pinned (see its README), which is why the entity - not just its cover
id - is passed across the seam.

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

- **Reads never throw.** The disk answer is emitted first and revalidation
  failures are silent. Offline, the cached value is the final emission.
- **Search is just a list**, so it follows the same rule: the disk answers at
  once and the wire's filtered page replaces it when it arrives. There is no
  server-first path to fall back from.
- **`refresh` cannot throw at the caller** - it is fire-and-forget. A call the
  server could not answer leaves the cache as it was.
- **Mutations throw**, after rolling back the local write where there is one.
- Track lists reconstruct from the SQLite rows; a request that was never loaded
  reads as its disk answer (empty until connectivity returns).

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
| `search3` | ok for length >= 2; a 1-char query returns empty - **no longer used**, search is now a filtered collection page |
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
- `:mediaLibrary:library` covers the memories and their wiring:
  `PagedMemoryTest`/`PagedMemoryWireTest` (per-page disk+wire fill, refresh,
  invalidation, detail re-reads), `SimpleMemoryTest` (fill, dedupe, `onRemote`),
  and the repository-level `RepositoryReadsTest`, `MediaRepositoryFlowTest`,
  `ConsistencyTest`, `DetailStateTest`, `ActionsTest`, `NetworkContractTest`,
  `SearchTest` and `ConnectivityMonitorTest`.
- `:mediaLibrary:mediaSources` runs `CoilMediaSourcesTest`, 6 Robolectric tests
  of the `CoverLoader` seam: the `Loading`/`Ready`/`Missing` contract, blank ids,
  the url's id and size, size clamping and the audio source.
- `:mediaLibrary:network` has `BackendIntegrationTest`, which talks to a real
  server; credentials are read from Gradle properties so nothing secret is
  committed:

  ```
  ./gradlew :mediaLibrary:network:testDebugUnitTest -Pnd.host=... -Pnd.user=... -Pnd.pass=...
  ```
