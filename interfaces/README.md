# :interfaces

The contract hub. Depends on nothing, and every other module depends on it.

Everything in here is a declaration: the three interfaces (`MediaLibrary`,
`ImageSource`, `Player`) and the types they exchange, under `types/`. No
implementations, no networking, no UI.

## Types

- `types/base` — the four domain rows: `Track`, `Album`, `Artist`, `Playlist`.
- `types/opaque` — `LazyList`/`Entry`, `Queue`, `CoverArt`.
- `types/variants` — `TrackList`, `SortType`, `SortOrder`, `SearchResult`,
  `PlayerState`.

## Rules the declarations carry

- **Types are complete.** No nullable fields, no placeholders. Anything the
  server returns half-known is dropped or filled in at the mapping layer, so a
  screen never has to render around a missing field.
- **Long lists are lazy, short lists are not.** Lists that can grow unbounded
  (`getTracks`, `getAlbums`, `getArtists`, `search`) come back as
  `Flow<LazyList<T>>`. `LazyList` knows its `size` up front but its rows are
  handles: `get(i)` returns an `Entry<T>`, `peek()` a value if already known and
  `observe()` the row as it loads. An `Entry` is cheap and ephemeral - create it
  on demand, do not store it. `LazyList` deliberately has no `iterator`,
  `toList()`, `contains()` or `indexOf()`, each of which would be a silent O(n).
  Bounded lists (`getPlaylists`, `artistAlbums`) are a plain `List`.
- **Mutations are the only suspending writes.** `setRating`, `setStarred` and
  `scrobble` return once the write is done; everything else is a `Flow`.

Implementation notes for each interface live in the module that implements it.
Where the modules sit and what may depend on what: see `ARCHITECTURE.md`.
