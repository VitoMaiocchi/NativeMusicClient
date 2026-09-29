# :imageSource

Implements `interfaces.ImageSource`: cover art for the four domain types, from
network or cache, as something the UI can draw.

## The class

```kotlin
package ch.vitomaiocchi.navidromeclient.imageSource

class CoilImageSource(
    context: Context,
    library: MediaLibrary,
    diskCacheBytes: Long = DEFAULT_DISK_CACHE_BYTES, // 1 GiB
) : ImageSource
```

Only `interfaces.ImageSource` and `types.CoverArt` are public. No Coil type,
`Context`, `MediaLibrary` or URL is exposed. The public constructor delegates to
an `internal` constructor taking `(String, Int) -> String` and an internal
`CoverLoader`; that is the seam the JVM tests drive, so no test builds a real
`ImageLoader` or touches the network. `:app` builds it once with the same
`MediaLibrary` it hands to the rest of the app.

All four overloads behave identically: read the entity's `coverArt` id, build one
request, return one flow.

## Notes

- **Coil-backed.** Coil owns the memory cache, the disk cache, downsampling and
  request cancellation. No Coil type leaves this module - the UI never sees a url
  or an `ImageLoader`.
- **Urls come from `MediaLibrary.getImageUrl`,** never from the network layer
  directly. That dependency is why `:imageSource` is wired after `:mediaLibrary`.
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

## The flow

For `coverArt(entity, size)`:

1. `id = entity.coverArt`, `pixels = size.coerceAtLeast(1)`.
2. Always emit `CoverArt.Loading` first, whatever the id - the UI never hangs on
   its initial state.
3. Blank id -> emit `CoverArt.Missing`; no request is built.
4. Otherwise `url = library.getImageUrl(id, pixels)`:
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

## Build

`gradle/libs.versions.toml` carries `coil = "3.3.0"` and the two aliases;
`imageSource/build.gradle.kts` declares `coil` and `coil-network-okhttp`
(implementation), plus `junit`, `robolectric` and `kotlinx-coroutines-test` for
tests. No `okhttp` dependency is declared: this module names no OkHttp type.
Coil's `coil-network-okhttp` finds the network fetcher through its `ServiceLoader`
target, so `https://...` urls work without an explicit
`OkHttpNetworkFetcherFactory`.

Coil 3 is used over Coil 2 because the project is on Kotlin 2.2 / AGP 9. Version
**3.3.0** specifically: it is the newest Coil built against Kotlin 2.2 (3.4.0+ are
built with Kotlin 2.3/2.4 and their metadata can be rejected by this project's
2.2.10 compiler).

## Files

```
imageSource/src/main/java/ch/vitomaiocchi/navidromeclient/imageSource/
`-- CoilImageSource.kt     ImageSource impl, CoverLoader seam, private loader construction
imageSource/src/test/java/ch/vitomaiocchi/navidromeclient/imageSource/
`-- CoilImageSourceTest.kt Robolectric tests of the flow contract, fake CoverLoader
```

The loader configuration and the internal `CoverLoader` seam live in the same
file as the class - small enough not to need splitting.

## Known limitation

The cover url is deterministic from `id + size`, so if artwork changes
server-side for an unchanged id, Coil keeps serving the stale cached image. No
cache-busting or explicit invalidation is added; this is documented, not solved.

## Verification

`./gradlew :imageSource:testDebugUnitTest` passes: 7 Robolectric tests of the
`CoverLoader` seam, offline and deterministic, covering the blank id, success,
failure, url/size, size clamping, playlist pinning and per-entity overloads.

One environmental caveat: a committed test cannot assert decoded pixels.
Robolectric's `ImageDecoder` shadow fails for a file-backed source - exactly the
path Coil's decoder takes - so the tests exercise the seam rather than the
network. A failure there surfaces as `CoverArt.Missing` plus one log line, not a
crash.
