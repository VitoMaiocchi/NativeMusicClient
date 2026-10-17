# :mediaLibrary:mediaSources

Implements `mediaLibrary.interfaces.MediaSources`: cover art for the four domain
types, and the audio source for a track. It is one half of the public
`MediaLibrary`, kept out of `:mediaLibrary:library` so the library logic never
learns that covers come from Coil or that a track is a url.

## The class

```kotlin
package ch.vitomaiocchi.navidromeclient.mediaSources

class CoilMediaSources(
    context: Context,
    coverArtUrl: (coverArtId: String, size: Int) -> String,
    streamUrl: (trackId: String) -> String,
    diskCacheBytes: Long = DEFAULT_DISK_CACHE_BYTES, // 1 GiB
) : MediaSources
```

Only `mediaLibrary.interfaces.MediaSources`, `types.CoverArt` and
`types.AudioSource` are public. No Coil type, `Context` or URL is exposed. The
public constructor delegates to an `internal` constructor taking the same two
url builders and an internal `CoverLoader`; that is the seam the JVM tests drive,
so no test builds a real `ImageLoader` or touches the network. The `:mediaLibrary`
composition root builds it with the same `RemoteLibrary` it hands to the rest of
the library, passing `remote::coverArtUrl` and `remote::streamUrl`.

One cover entry point covers every kind: it reads the item's `coverArt` id,
picks the size (a playlist's is pinned, see below), builds one request and
returns one flow.

## Notes

- **Coil-backed.** Coil owns the memory cache, the disk cache, downsampling and
  request cancellation. No Coil type leaves this module - the UI never sees a url
  or an `ImageLoader`.
- **Urls come from the `RemoteLibrary` seam as plain `(String, Int) -> String` /
  `(String) -> String` functions.** The module never names a protocol, so it does
  not depend on `:mediaLibrary:network` or `:mediaLibrary:library`.
- **Those urls carry credentials,** so the `ImageLoader` must not log them. On
  failure only the cover size and the throwable's class name are logged, never the
  url or its message.
- **The disk cache is permanent, under `filesDir`, and bounded.** A `DiskCache`
  rooted at `context.filesDir/image_cache` (never `cacheDir`, which the system may
  evict) capped at `diskCacheBytes`. The default is 1 GiB; change the constant or
  pass a different value.
- **Playlist covers are always fetched full-resolution.** Album and artist art is
  a fixed file the server can resize, but a playlist cover is *generated* and
  Navidrome mints a fresh image per request. With a size per call the ui's small
  blurred stand-in would be a different picture from the cover it stands in for,
  so every playlist request is pinned to one size (`PLAYLIST_COVER_PIXELS`, 1024)
  - in the url and the Coil request alike - and comes back from Coil's cache as
  the same image.
- **`allowHardware(false)`.** The UI extracts a palette with `Bitmap.getPixels`,
  which throws on a hardware bitmap, so this module always hands back software
  bitmaps.
- **Audio is primitive and always a url.** `audioSource(track)` wraps
  `streamUrl(track.id)` in `AudioSource.Network`: no probing, no local files, no
  failure state. The url carries the request's auth.

## The flow

For `coverArt(item, size)`:

1. `id = item.coverArt`, `pixels = if (item is Playlist) PLAYLIST_COVER_PIXELS else size.coerceAtLeast(1)`.
2. Always emit `CoverArt.Loading` first, whatever the id - the UI never hangs on
   its initial state.
3. Blank id -> emit `CoverArt.Missing`; no request is built.
4. Otherwise `url = coverArtUrl(id, pixels)`:
   - success -> decode to a `Bitmap` -> `CoverArt.Ready`;
   - a failed request or an unreadable image -> `CoverArt.Missing`.

`size` is pixels (the ui passes `Dp.roundToPx()`), and it is also part of the url,
so different sizes are distinct Coil cache keys.

| Situation | Emission |
| --- | --- |
| blank `coverArt` id | `Loading` then `Missing` (no request built) |
| cache hit / fetch success | `Loading` then `Ready(bitmap)` |
| server / network / decode failure | `Loading` then `Missing` - never a terminating throw |
| unknown id (server has no art) | Navidrome answers with a placeholder image, so this still becomes `Ready`; `Missing` is reserved for blank ids and failures |
| `size <= 0` | clamped to 1px so a request can still be built |
| playlist cover | always requested at `PLAYLIST_COVER_PIXELS` (1024) |

`audioSource(track)` is synchronous and returns `AudioSource.Network(url)` where
`url = streamUrl(track.id)`.

## Build

`gradle/libs.versions.toml` carries `coil = "3.3.0"` and the two aliases;
`mediaLibrary/mediaSources/build.gradle.kts` declares `:interfaces` (`api`),
`:mediaLibrary:interfaces`, `coil` and `coil-network-okhttp` (implementation),
plus `junit`, `robolectric` and `kotlinx-coroutines-test` for tests. No `okhttp`
dependency is declared: this module names no OkHttp type. Coil's
`coil-network-okhttp` finds the network fetcher through its `ServiceLoader`
target, so `https://...` urls work without an explicit
`OkHttpNetworkFetcherFactory`.

Coil 3 is used over Coil 2 because the project is on Kotlin 2.2 / AGP 9. Version
**3.3.0** specifically: it is the newest Coil built against Kotlin 2.2 (3.4.0+ are
built with Kotlin 2.3/2.4 and their metadata can be rejected by this project's
2.2.10 compiler).

## Files

```
mediaLibrary/mediaSources/src/main/java/ch/vitomaiocchi/navidromeclient/mediaSources/
`-- CoilMediaSources.kt     MediaSources impl, CoverLoader seam, private loader construction
mediaLibrary/mediaSources/src/test/java/ch/vitomaiocchi/navidromeclient/mediaSources/
`-- CoilMediaSourcesTest.kt Robolectric tests of the flow contract, fake CoverLoader
```

The loader configuration and the internal `CoverLoader` seam live in the same
file as the class - small enough not to need splitting.

## Known limitation

The cover url is deterministic from `id + size`, so if artwork changes
server-side for an unchanged id, Coil keeps serving the stale cached image. No
cache-busting or explicit invalidation is added; this is documented, not solved.

## Verification

`./gradlew :mediaLibrary:mediaSources:testDebugUnitTest` passes: 6 Robolectric
tests of the `CoverLoader` seam, offline and deterministic, covering the blank
id, success, failure, url/size, size clamping and the audio source.

One environmental caveat: a committed test cannot assert decoded pixels.
Robolectric's `ImageDecoder` shadow fails for a file-backed source - exactly the
path Coil's decoder takes - so the tests exercise the seam rather than the
network. A failure there surfaces as `CoverArt.Missing` plus one log line, not a
crash.
