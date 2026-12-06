# Media Sources - Type III

This is a Type III module. All code in here is AI written and may be rewritten at will.
Every file must carry the Type III header from the top level README and no other comments.
Do not edit this README or any interface.

## What to implement

Two independent classes in `ch.vitomaiocchi.navidromeclient.mediaLibrary.mediaSources`.
Read `CoverStore`, `OfflineAudio` and `RemoteLibrary` in `:mediaLibrary:interfaces` and
`Entry`, `CoverArt`, `AudioSource` in `:interfaces` first.

The constructors are fixed and must not change:

```kotlin
class DiskCoverStore(context: Context, remote: RemoteLibrary) : CoverStore
class DiskOfflineAudio(context: Context, remote: RemoteLibrary) : OfflineAudio
```

`remote` is only used for `coverArtUrl`, `streamUrl` and `connection`. All bytes are fetched here
with OkHttp from those URLs (they already contain the credentials).

## Libraries

- OkHttp 5 (`okhttp3.*`, with okio) for downloads. One shared `OkHttpClient` for the module.
- Android framework: `android.graphics.ImageDecoder`, `android.util.LruCache`, `Bitmap`, `ActivityManager`.
- kotlinx-coroutines (from `:interfaces`).

Do not add an image loading library (Coil, Glide): this class is the image loader.

## DiskCoverStore

Covers are the most performance critical part of the app. Grids of covers are scrolled fast.
A scroll frame must never wait for anything in here.

### Size buckets

Round every requested `size` (pixels) up to one of `128, 256, 512, 1024` (anything above is 1024).
The bucket is used for the URL (`remote.coverArtUrl(id, bucket)`), the caches and decoding.
This keeps the number of distinct images small and the cache hit rate high.
The memory key is `"$coverArtId@$bucket"`.

### Entry

`coverArt(coverArtId, size)` returns an `Entry<CoverArt>` immediately. It must not do any work
except computing the key. Return a small object; do not start loading in `coverArt` itself.

- blank `coverArtId`: an Entry whose `peek()` is `CoverArt.Missing`.
- `peek()`: only looks into the memory cache. Returns `Ready(bitmap)` if the bucket (or a larger
  bucket of the same id) is in memory, `Missing` if the id is known to be missing, else `null`. O(1), no locks held for long.
- `observe()`: `flow { peek()?.let { emit(it); return@flow }; emit(null); emit(load(key)) }`.
  This exact behaviour is required by the `Entry` contract: a loaded value is emitted immediately and never changes.

### Loading

`load(key)` goes through the levels in order and stops at the first hit:

1. memory (`LruCache`)
2. pinned file `filesDir/covers_pinned/<coverArtId>` (always stored at bucket 512)
3. disk cache file `cacheDir/covers/<coverArtId>@<bucket>`
4. network: `remote.coverArtUrl(id, bucket)`, the raw response bytes are written to the disk cache file
   (write to a `.tmp` file and rename). Never re-encode images.

Rules:

- Deduplicate: a `HashMap<String, Load>` (guarded by a lock) of loads in flight. Every observer of the
  same key awaits the same `Deferred`. A `Load` counts its observers; when the count drops to zero before
  it finished (the user scrolled away) cancel it. This is what keeps fast scrolling cheap.
- Concurrency: network fetches on `Dispatchers.IO.limitedParallelism(4)`, decoding on
  `Dispatchers.Default.limitedParallelism(2)`. Never decode on `Dispatchers.IO` without a limit and never on Main.
- Decoding: `ImageDecoder.decodeBitmap(ImageDecoder.createSource(file or ByteBuffer))` with
  `setTargetSize` so the longer side equals the bucket (keep the aspect ratio, never upscale) and
  `allocator = ImageDecoder.ALLOCATOR_HARDWARE`. Hardware bitmaps live in GPU memory, are not on the
  Java heap and are drawn by Compose without an upload. Never decode a full resolution image.
- HTTP 404 or an undecodable image: the result is `CoverArt.Missing`. Remember missing keys in a small
  in-memory set so they are not refetched. Never write a missing marker to disk.
- `IOException` (offline, server unreachable): do not emit `Missing` (a loaded value never changes).
  Suspend until `remote.connection` is `ONLINE` again and retry. The observer keeps showing its placeholder.
  Before that, if any other bucket of the same id exists in memory or on disk, decode that one instead.

### Memory cache

`android.util.LruCache<String, Bitmap>` with `sizeOf = bitmap.allocationByteCount`.
Max size: 1/8 of `ActivityManager.memoryClass` in bytes. Also cache decoded results of levels 2 and 3.

### Disk cache

Max 300 MB in `cacheDir/covers`. Trim in the background: once at startup and after every 50 writes,
delete the files with the oldest `lastModified` until below 250 MB. Touch (`setLastModified`) a file
when it is read from disk so trimming is LRU.

### pin

`pin(coverArtIds)` replaces the pinned set. In one background job (cancel the previous one):
delete pinned files that are not in the set, then download the missing ones one at a time
(bucket 512, only while `ONLINE`). Pinned covers are what makes the offline library show covers.

## DiskOfflineAudio

Downloads whole audio files for offline use. It knows nothing about lists.

### Storage

- Files in `filesDir/offline/<trackId>`. Download to `<trackId>.part`, rename when complete.
  Delete all `.part` files at startup.
- `offlineTracks`: a `MutableStateFlow<Set<String>>` of the ids of complete files.
  Initially empty; fill it in a background job at startup by listing the directory (one `listFiles`).
  Emit a new set only when it changes.
- `audioSource(trackId)`: `AudioSource.File(path)` if the id is in `offlineTracks.value`, else
  `AudioSource.Network(remote.streamUrl(trackId))`. This is a set lookup. No disk access, no network.
  The player calls it for every track change.

### setOfflineSet(trackIds, maxMb)

Returns immediately. Store the latest request and wake one worker coroutine
(a `Channel<Unit>(Channel.CONFLATED)`). The worker:

1. Deletes every file whose id is not in `trackIds` and updates `offlineTracks`.
2. Walks `trackIds` in order, summing file sizes. Existing files count towards `maxMb`.
3. Downloads missing tracks one at a time (never in parallel: downloads must not starve playback
   bandwidth) until the next file would exceed `maxMb`. A downloaded file that exceeds the budget is
   deleted again and the walk stops.
4. Only downloads while `remote.connection.value == ONLINE`; otherwise suspends until it is.
5. If a newer request arrives, it restarts from step 1. A running download of a track that is still
   in the new set may finish first.

`progress` is a `MutableStateFlow<DownloadProgress>`: `current` is the id being downloaded,
`done` the number of tracks of the set already downloaded, `total` the number of tracks of the set
that fit into the budget so far (an estimate is fine). `current = null` when idle.

Copy with okio (`response.body.source()` into `file.sink().buffer()`) in 64 KB chunks and check for
cancellation between chunks. A failed download deletes its `.part` file and is retried later.

## Performance

- Both constructors run on the main thread during app start: no IO in the constructors.
  Only create objects and launch background jobs in a `CoroutineScope(SupervisorJob() + Dispatchers.IO)`.
- `coverArt`, `Entry.peek`, `audioSource` and `offlineTracks.value` are called on hot paths
  (composition, scrolling, track changes). They must be O(1) memory lookups.
- Bitmaps are decoded once per key and shared. Never decode the same image twice concurrently.
- No polling. Waiting for connectivity means suspending on `remote.connection.first { it == ONLINE }`.

## Testing

Bucketing, key building and the offline budget walk can be unit tested with a fake `RemoteLibrary`.
