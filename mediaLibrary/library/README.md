# Library - Type III

This is a Type III module. All code in here is AI written and may be rewritten at will.
Every file must carry the Type III header from the top level README and no other comments.
Do not edit this README or any interface.

## What to implement

`CachedMediaLibrary` in `ch.vitomaiocchi.navidromeclient.mediaLibrary.library`.
It implements the top level `MediaLibrary` (`:interfaces`) using only the interfaces of
`:mediaLibrary:interfaces`. Read `MediaLibrary`, `LazyList`, `Entry`, `AbstractList` and every
interface in `:mediaLibrary:interfaces` first. The requirements comment in `MediaLibrary` is binding.

The constructor is fixed and must not change:

```kotlin
class CachedMediaLibrary(
    context: Context,
    remote: RemoteLibrary,
    cache: LibraryCache,
    covers: CoverStore,
    offlineAudio: OfflineAudio,
) : MediaLibrary
```

The UI and the player both read everything through this class. It decides what is loaded when.

## Libraries

- kotlinx-coroutines (from `:interfaces`): `Flow`, `StateFlow`, `shareIn`, `Mutex`, `Deferred`.
- Kotlin stdlib: write the LRU caches as a small class on `LinkedHashMap(accessOrder = true)`.
  Do not use `android.util.LruCache` here, it does not run in JVM unit tests.
- Android framework: `SharedPreferences`, `Application.ActivityLifecycleCallbacks`, `org.json`.
- Tests: JUnit 4 and kotlinx-coroutines-test are available in `src/test`.

## Overview

```
UI / Player
   |  getList, getTrack, ...            (flows of immutable snapshots)
CachedMediaLibrary
   |-- memory: item LruCaches + per list state
   |-- LibraryCache   (disk, instant start and offline)
   |-- RemoteLibrary  (server, revalidation)
   |-- CoverStore, OfflineAudio (pass through)
```

Reads always answer from memory or the disk cache first and revalidate with the server in the
background. The UI never waits for the network if something is cached.

## Simple delegations

- `connection` = `remote.connection`
- `offlineTracks` = `offlineAudio.offlineTracks`
- `coverArt(id, size)` = `covers.coverArt(id, size)`
- `audioSource(track)` = `offlineAudio.audioSource(track.id)`

Do not wrap these in new flows or add work to them. They are on hot paths.

## Mapping

`LibTrack -> Track`, `LibAlbum -> Album`, `LibArtist -> Artist`, `LibPlaylist -> Playlist` by
field name. Keep the mapped domain objects in memory LRU caches (tracks 5000
entries, albums 2000, artists 1000, playlists 200) and reuse the same instance as long as the item
is unchanged. Equal instances let Compose skip recomposition.

## getList

### Shared list state

One `ListState` per `AbstractList`, kept in a map (LRU of the 50 most recently used lists, search
queries create many lists). `getList(list)` returns the flow of that state, created with
`shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)`. The UI and the player observing
the same list share one state and one set of loads.

A `ListState` holds:

- `total: Int`
- `ids: Array<String?>` of size `total`, the ids known so far (from cache or server)
- `pageFetchedAt: LongArray` per page, when the page was last confirmed by the server in this process
- the in-flight page loads (`HashMap<Int, Deferred<Unit>>`)

Page size is 50, pages are aligned (`page = index / 50`).

### Snapshots

Every emission is an immutable `LazyList` snapshot:

- `size` is the total at creation.
- It owns a copy of `ids` and an `AtomicReferenceArray<T?>` of items of the same size, filled with the
  items already in memory at creation.
- `get(i)` returns a tiny `Entry` object (snapshot + index). Never create all entries up front.
- `Entry.peek()` = `items[i]` (may be `null`). Never blocks, never loads.
- `Entry.observe()` = `flow { peek()?.let { emit(it); return@flow }; emit(null); emit(awaitItem(i)) }`.
  `awaitItem` loads the page of `i` through the `ListState` and then fills the slot with
  `compareAndSet(null, value)`. A filled slot is never overwritten: the snapshot stays immutable for
  everything that was loaded. Content changes come as a new snapshot.
- `slice(from, count)` is an O(1) view with an offset onto the same snapshot.

A new snapshot is emitted when the total or ids of the list change, or when a loaded item changes
(rating, starred, metadata). Rebuild at most every 100 ms per list (conflate changes, then build once).

### First emission

On first subscription read `cache.listInfo` and the first page from the cache.
If the cache has the list, emit a snapshot immediately (this is one or two indexed queries, a few ms).
If not, wait for the first server page and emit then. If that fails, emit an empty snapshot
(`size = 0`). Never emit an empty snapshot while a first load is still running: the UI would flash "empty".

### Loading a page

1. In memory? Done.
2. `cache.listPage(list, start, 50)`, then `cache.tracks(ids)` (or albums/artists/playlists).
   If all present, put them into memory and the snapshot. Done (but still revalidate, see below).
3. Otherwise or when stale fetch from the server:
   - `TrackList.Library`, `AlbumList.Library`, `ArtistList.Library`: `remote.*Page(list, start, 50)`,
     then `cache.put*(page.items)` and `cache.putListPage(list, start, ids, page.total)`.
   - `TrackList.Album(id)`: `remote.album(id)` returns the album and all tracks in one call. Put the
     album, the tracks and the whole list (`putListPage(list, 0, ids, ids.size)`).
   - `TrackList.Playlist(id)`: `remote.playlist(id)`, same.
   - `AlbumList.Artist(id)`: `remote.artist(id)`, same with the albums.
   - `PlaylistList`: `remote.playlists()`, same.
   - `TrackList.Empty`: always an empty list, no IO.
   - `null` from a detail call means the item no longer exists: `cache.clearList(list)` and emit an empty list.
4. Prefetch: when an index within 10 of the end of its page is awaited, also load the next page.

Concurrent loads of the same page share one `Deferred`. A load is not cancelled when the observer
that started it goes away (other observers may need it), but it is never started for pages nobody observed.

### Revalidation

Requirement: shown data is revalidated if older than a short time, and on return to the foreground.

- A page served from the cache whose `pageFetchedAt` is older than 60 seconds (or unset) is refetched
  in the background when one of its entries is observed. Detail based lists (album, playlist, artist
  albums, playlists) are one "page".
- On return to the foreground reset `pageFetchedAt` of all lists that currently have subscribers and
  revalidate their first page.
- When `connection` changes to `ONLINE`, do the same.
- If a server page shows a different total, the cache clears the rest of the list (see
  `LibraryCache.putListPage`) and the next snapshot has the new size.

Foreground detection: register `Application.ActivityLifecycleCallbacks` on
`context.applicationContext as Application` and count started activities (0 -> 1 is "foreground").

### Changes

Collect `cache.changes` once in `scope`. For each `Change`:

- `lists`: the matching `ListState` re-reads the affected range from the cache and emits a new snapshot.
- `items`: reload these ids from the cache into the memory caches, then every `ListState` that contains
  one of them (keep a `HashSet<String>` of loaded ids per state) emits a new snapshot.
  Single item flows (`getTrack` etc.) re-emit.

## getTrack, getAlbum, getArtist, getPlaylist

`flow` that emits from memory or `cache` first (or `null` if unknown), then revalidates with
`remote.track/album/artist/playlist(id)` if not confirmed in the last 60 seconds and writes the result
to the cache, then re-emits on every `Change` containing the id. `distinctUntilChanged()`.
If the remote says the item does not exist, emit `null`. If the remote throws, keep the cached value.

## refresh(list)

Forces a server fetch of the first page (or the detail) of the list and of the starred set,
ignoring `pageFetchedAt`. Returns `false` if the remote throws, `true` otherwise.

## Starred and ratings

Changes made on other clients must show up within seconds without reloading lists.

- `remote.starred()` is fetched at startup (once online), on return to the foreground, on `refresh`,
  and every 30 seconds while at least one flow of this library has a subscriber
  (count subscribers with `onStart`/`onCompletion`). Never poll while nothing is observed.
- After a fetch: `cache.putTracks/putAlbums/putArtists` with the returned items, then
  `cache.replaceStarred(ids...)`. The cache only announces what changed.
- If the set of starred ids changed, revalidate all lists with `SortType.STARRED_DATE`.

`setRating(item, rating)` / `setStarred(item, starred)`:

1. Write to the cache first (`cache.setRating` / `cache.setStarred`). The change shows up in all
   emitted data immediately through `changes`.
2. Call the remote. On failure revert the cache to the old value and rethrow.

`scrobble(track, timestamp)`: call `remote.scrobble`. On failure keep it in an in-memory list and
retry when `connection` becomes `ONLINE`.

## Offline audio planner

`setOfflineCacheSize(sizes, globalMax)`:

- Persist the configuration in `SharedPreferences` (encode `AbstractList` with `org.json`, one object
  per variant with a `"type"` field). Load it at startup in the background.
- Run the planner in one background job (cancel the previous one). It also runs at startup and when
  `connection` becomes `ONLINE`, at most once per hour otherwise.
- Planner: for each `(list, count)` in order resolve the first `count` items through the same page
  loading as `getList`. Albums, artists and playlists expand to their tracks (`TrackList.Album`,
  `AlbumList.Artist` then albums, `TrackList.Playlist`). Concatenate the track ids in order, remove
  duplicates keeping the first. Call `offlineAudio.setOfflineSet(ids, globalMax)`.
  Call `covers.pin(...)` with the cover ids of those tracks and of the albums/artists/playlists involved.
- Resolving must not flood the server: pages are loaded one after another, not in parallel.

`getOfflineCacheSize()`: combine the planned lists with `offlineTracks`. For each list: number of its
items that are fully downloaded and MB used (`LibTrack.size`) by tracks not already counted for an
earlier list. Recompute at most once per second.

`currentlyDownloading()`: map `offlineAudio.progress` to `Triple(track, done, total)`, resolving the
track from memory or the cache (`mapLatest`).

## Performance

- `scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)`. All DB and network work happens on
  `Dispatchers.IO` inside the other modules. Nothing here may run on Main. Flows returned to the UI use
  `flowOn(Dispatchers.Default)` where they do work.
- The constructor runs on the main thread at app start: only create objects, register callbacks and
  launch background jobs.
- Never load a whole list. Only pages that are observed (plus one prefetch page) are loaded.
- Never sync the whole library. There is no full sync anywhere.
- `peek()` and `get(i)` are called during composition for every visible row: O(1), no allocation
  besides the tiny `Entry`, no locks shared with loading code (use the atomic array).
- Snapshot rebuilds copy the id array: O(total). That is why they are conflated to at most one per
  100 ms per list. Unchanged items keep their instances.
- Do not emit a snapshot when nothing changed (compare total and ids, and item instances, before emitting).

## Testing

Keep the Android specific parts (lifecycle callbacks, `SharedPreferences`) behind small private
classes so the rest runs in JVM unit tests. Write unit tests with fakes of the four interfaces for: first emission from cache, revalidation
producing a new snapshot, immutability of an old snapshot after a change, optimistic `setStarred`
and revert, and the planner order and deduplication.
