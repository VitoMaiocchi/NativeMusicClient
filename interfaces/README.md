# :interfaces

The contract hub. Depends on nothing, and every other module depends on it.

Everything in here is a declaration: the two interfaces (`MediaLibrary`,
`Player`) and the types they exchange, under `types/`. No implementations, no
networking, no UI.

The source half of `MediaLibrary` — the `MediaSources` seam that turns an entity
into a `CoverArt` or a track into an `AudioSource` — lives next to its
implementation in `:mediaLibrary:interfaces`, not here, so it can be wired inside
the `:mediaLibrary` subtree without becoming part of the app-facing contract.

## Types

- `types` — `MediaItem` and the four rows that implement it: `Track`, `Album`,
  `Artist`, `Playlist`.
- `types/opaque` — `LazyList`/`Entry`, `Queue`, `CoverArt`, `AudioSource`.
- `types/variants` — `AbstractList` and its four variants (`TrackList`,
  `AlbumList`, `ArtistList`, `PlaylistList`), `SortType`, `SortOrder`,
  `PlayerState`.

## The surface

```kotlin
fun offline(): Flow<Boolean>

fun <T : MediaItem> getList(list: AbstractList<T>): Flow<LazyList<T>>
fun <T : MediaItem> getItem(id: String): Flow<T?>
fun <T : MediaItem> refresh(list: AbstractList<T>)

suspend fun scrobble(track: Track, timestamp: Duration)
suspend fun setRating(item: MediaItem, rating: Int)
suspend fun setStarred(item: MediaItem, starred: Boolean)

fun coverArt(item: MediaItem, size: Int): Flow<CoverArt>
fun audioSource(track: Track): AudioSource
```

A list is named by the variant, and the variant says what it holds:
`TrackList.Album`, `TrackList.Playlist` and `TrackList.Library`,
`AlbumList.Artist` and `AlbumList.Library`, `ArtistList.Library`, and
`PlaylistList`. The type parameter of `getList` is the row the variant holds, so
a caller never casts: `getList(TrackList.Album(id))` is a
`Flow<LazyList<Track>>`.

A library list also carries the **query** it is filtered by. There is no
separate search call: a search is the same sorted list with one more word in
it, and an empty query means the whole list. A query is a filter on the rows
the list would otherwise hold, matched against the entity's own display fields
(title and artist for tracks, name and artist for albums, name for artists).
`PlaylistList` is a single object with no query, so playlists are not searched.

`getItem` resolves whichever kind the id names; the caller only names the type
it expects, and an id whose kind is not known reads as `null`.

## Rules the declarations carry

- **Types are complete.** No nullable fields, no placeholders. Anything the
  server returns half-known is dropped or filled in at the mapping layer, so a
  screen never has to render around a missing field.
- **Every list is lazy, and every row is a handle.** `getList` returns
  `Flow<LazyList<T>>`, including the short ones (a playlist list, an artist's
  albums): the length is known up front, but its rows are handles. `get(i)`
  returns an `Entry<T>`, `peek()` a value if already known and `observe()` the
  row as it loads. An `Entry` is cheap and ephemeral - create it on demand, do
  not store it. `LazyList` deliberately has no `iterator`, `toList()`,
  `contains()` or `indexOf()`, each of which would be a silent O(n).
- **Mutations are the only suspending writes.** `setRating`, `setStarred` and
  `scrobble` return once the write is done. `refresh` is not a write the caller
  waits for: it returns immediately and the list it names re-reads in the
  background, so a reader observes the result through the flow rather than a
  return value.

Implementation notes for each interface live in the module that implements it.
Where the modules sit and what may depend on what: see `ARCHITECTURE.md`.
