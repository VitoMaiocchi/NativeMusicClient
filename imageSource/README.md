# :imageSource

Implements `interfaces.ImageSource`: cover art for the four domain types, from
network or cache, as something the UI can draw.

## Notes

- **Coil-backed.** Coil owns the memory cache, the disk cache, downsampling and
  request cancellation. No Coil type leaves this module - the UI never sees a
  url or an `ImageLoader`.
- **Urls come from `MediaLibrary.getImageUrl`,** never from the network layer
  directly. That dependency is why `:imageSource` is wired after
  `:mediaLibrary`.
- **Playlist covers are always fetched full-resolution.** Album and artist art is
  a fixed file the server can resize, but a playlist cover is *generated* and
  Navidrome mints a fresh image per request. With a size per call the ui's small
  blurred stand-in would be a different picture from the cover it stands in for,
  so every playlist request is pinned to one size (`PLAYLIST_COVER_PIXELS`) - url
  and Coil request alike - and comes back from Coil's cache as the same image.
- **Those urls carry credentials,** so the `ImageLoader` must not log them.
- **A permanent cache means `filesDir`, not `cacheDir`** - anything under
  `cacheDir` can be evicted by the system. Caching every cover of a large
  library is unbounded real user storage, so the prefetch policy needs a bound
  that is not "all of it".
- **A failed request throws** on the returned `Flow`, which terminates it;
  `CoverArt.Loading` and `CoverArt.Missing` are ordinary values, because the UI
  has to keep drawing either way.

---

# Implementation plan

Status: implemented. Answers to the open questions are folded in below; the
question list is kept at the end as a record. Nothing outside `:imageSource` and
`gradle/libs.versions.toml` (catalog aliases only) was changed. `:app` has **not**
been rewired to build a `CoilImageSource` - that is another module and is left to
its owner.

## 1. What carries over from the old project context, and what does not

The context file (`context(2).txt`) predates the six-module layout and describes
`ImageSource` as *a thin wrapper around a URL* that the UI hands to Coil. The
current tree says otherwise, and the tree wins:

| Old context | Current tree | Verdict |
| --- | --- | --- |
| `ImageSource` is a URL wrapper, no sealed type | `interfaces.ImageSource` returns `Flow<CoverArt>`; `CoverArt` is `Loading / Missing / Ready(Bitmap)` | **Out of scope** - not the shape we implement |
| UI calls Coil with the URL directly | UI calls `imageSource.coverArt(...)` and reads `bitmap`; `:ui` has no Coil dependency | **Out of scope** - `:imageSource` owns Coil |
| `MediaLibrary.imageSource(coverArtId, size): ImageSource?` | `MediaLibrary.getImageUrl(coverArtId, size): String` | **Superseded** |
| Images are Coil-cached, unbounded | Still true; Coil disk cache is the image cache | **Carries over** |
| Cover URL is deterministic from `id + size`; server-side art changes serve stale | Still true; explicitly "not required to solve now" | **Carries over as a documented limitation only** |
| Credentialed URLs must not be logged | Still true | **Carries over** |

Everything else in the context file (the three caches table, Room, RemoteMediator,
Player/Media3, DownloadManager, Hilt, WorkManager) is **out of scope for this
task**: this task implements `:imageSource` only and touches no other module.

The task is therefore: implement `interfaces.ImageSource` in this module, backed
by Coil, returning real `Bitmap`s through `Flow<CoverArt>`, using URLs obtained
from the `MediaLibrary` handed in at runtime.

## 2. Public surface

```kotlin
package ch.vitomaiocchi.navidromeclient.imageSource

class CoilImageSource(
    context: Context,
    library: MediaLibrary,
    diskCacheBytes: Long = DEFAULT_DISK_CACHE_BYTES, // 1 GiB
) : ImageSource
```

- Only `interfaces.ImageSource` and `types.CoverArt` are public. No Coil type,
  `Context`, `MediaLibrary` or URL is exposed.
- The public secondary constructor delegates to an `internal` constructor that
  takes `(String, Int) -> String` and an internal `CoverLoader`. That is the test
  seam: unit tests never build a real `ImageLoader` or touch the network.
- `:app` constructs it once (it is the composition root) and passes the already
  built `MediaLibrary` as the opaque interface type - this module never imports
  `:mediaLibrary`.
- All four overloads behave identically: read the entity's `coverArt` id, build
  one request, return one flow. Track/Album/Artist/Playlist differ only in which
  field the id comes from.

## 3. Build configuration

`gradle/libs.versions.toml` gains one `coil = "3.3.0"` version and the two
library aliases. `imageSource/build.gradle.kts` gains:

```kotlin
dependencies {
    api(project(":interfaces"))            // already there
    implementation(libs.coil)              // Coil 3 core + android
    implementation(libs.coil.network.okhttp)
    // test-only
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}
```

No `okhttp` dependency is declared: this module names no OkHttp type. Coil's
`coil-network-okhttp` finds the network fetcher through its `ServiceLoader`
target, so `https://...` URLs work without an explicit
`OkHttpNetworkFetcherFactory`. At app runtime OkHttp resolves to the version
`:mediaLibrary` already asks for (5.x), which is API-compatible with the 4.12
Coil compiles against.

Coil 3 is used over Coil 2 because the project is on Kotlin 2.2 / AGP 9 and Coil
3 is the current line. Version **3.3.0** specifically: it is the newest Coil
built against Kotlin 2.2 (3.4.0+ are built with Kotlin 2.3/2.4 and their metadata
can be rejected by this project's 2.2.10 compiler).

## 4. The `ImageLoader`

Built once, in the `CoilImageSource` constructor:

- **Disk cache - permanent, `filesDir`, bounded.** A `DiskCache` rooted at
  `context.filesDir` (never `cacheDir`, per the notes), capped at
  `diskCacheBytes` (default `DEFAULT_DISK_CACHE_BYTES` = 1 GiB). Two ways to
  change it later: edit the constant, or pass `diskCacheBytes` to the
  constructor. This is the "bound that is not all of it".
- **Memory cache** stays Coil's default (an in-memory fraction), which gives the
  synchronous-ish repeat hits the UI depends on when it comes back to a row.
- **No credential logging.** The loader gets no logging interceptor and no debug
  logger. On failure only the cover size and the throwable's class name are
  logged; the URL and the throwable message (which can embed the URL) are not.
  The URL does embed `u`/`t`/`s`.
- The loader is created with `applicationContext`.

## 5. The request

For `coverArt(entity, size)`:

1. `id = entity.coverArt`, and `pixels = size.coerceAtLeast(1)`. The flow is a cold
   `flow { ... }` that **always emits `Loading` first**, whatever the id:
   - emit `CoverArt.Loading` - the UI never hangs on its initial state;
   - if `id.isBlank()` -> emit `CoverArt.Missing` and return; no request is built
     and nothing is resolved;
   - otherwise `url = library.getImageUrl(id, pixels)`;
   - build `ImageRequest` with `.data(url)`, `.size(pixels, pixels)`,
     `.allowHardware(false)`, and execute it on the loader;
   - `SuccessResult` -> decode with `toBitmap()` -> emit `CoverArt.Ready(bitmap)`;
   - `ErrorResult` (or a decode failure) -> emit `CoverArt.Missing`.

`size` is pixels (the UI passes `Dp.roundToPx()`), and `size` is also part of the
URL, so different sizes are distinct Coil cache keys - the intentionally
cacheable behaviour the mediaLibrary salt is designed for.

**Exception - playlists.** `coverArt(playlist, size)` ignores `size` and always
requests `PLAYLIST_COVER_PIXELS` (1024), in both the url and the request. A playlist
cover is generated by the server and differs per request, so the size must not vary
between the ui's stand-in and final fetch, or they are two different pictures. One
fixed size makes the two requests identical: Coil de-duplicates them and the server
is asked once.

**Why `allowHardware(false)`:** the UI's `Palette` reads pixels with
`Bitmap.getPixels`, which throws on a hardware bitmap. The module must therefore
hand back software bitmaps (memory cost is the accepted trade-off).

## 6. File layout

```
imageSource/src/main/java/ch/vitomaiocchi/navidromeclient/imageSource/
`-- CoilImageSource.kt     ImageSource impl, CoverLoader seam, private loader construction
imageSource/src/test/java/ch/vitomaiocchi/navidromeclient/imageSource/
`-- CoilImageSourceTest.kt Robolectric tests of the flow contract, fake CoverLoader
```

The loader configuration and the internal `CoverLoader` seam live in the same
file as the class - small enough not to need splitting.

## 7. Behaviour summary

| Situation | Emission |
| --- | --- |
| blank `coverArt` id | `Loading` then `Missing` (no request built) |
| cache hit / fetch success | `Loading` then `Ready(bitmap)` |
| server / network / decode failure | `Loading` then `Missing` - never a terminating throw |
| unknown id (server has no art) | Navidrome answers with a placeholder image, so this still becomes `Ready`; `Missing` is reserved for blank ids and failures |
| `size <= 0` | clamped to 1px so a request can still be built |
| playlist cover | requested at `PLAYLIST_COVER_PIXELS` (1024) whatever `size` the caller passes, so the ui's two fetches for one cover are one request and one image |

## 8. Known limitation (carried over, not fixed)

The cover URL is deterministic from `id + size`, so if artwork changes server
-side for an unchanged id, Coil keeps serving the stale cached image. The context
file explicitly leaves this unsolved; this plan does the same and only documents
it. No cache-busting / explicit invalidation is added.

## 9. Open questions, and the answers

| # | Question | Answer |
| --- | --- | --- |
| 1 | Old context superseded? | Yes - `Flow<CoverArt>` + `MediaLibrary.getImageUrl`, Coil owned internally. |
| 2 | May the version catalog be edited? | Yes. |
| 3 | Coil 2 or 3? | Agent's choice -> Coil 3.3.0 (see 3). |
| 4 | Failure policy? | Map to `CoverArt.Missing`. |
| 5 | Disk cache bound? | Default 1 GiB, easy to change later (constant + constructor param). |
| 6 | Tests? | Add them if sensible; they are (see 6). |
| 7 | Always emit `Loading`? | Yes - for every id, blank ones included, so `Loading` then exactly one result is a total contract and the UI needs no special case. |
| 8 | Logging? | The URL actually does carry `u`/`t`/`s`, so only id/size/exception-class are logged; never the URL or message. |
| 9 | Two sizes per header? | Yes for album/artist art - the sizes differ and both are wanted. No for playlists: a playlist cover is generated per request, so it is pinned to one full size (`PLAYLIST_COVER_PIXELS`) or the stand-in and the final image disagree. |

Not solved here, intentionally: cache invalidation on server-side art change
(section 8), prefetching, and rewiring `:app` to instantiate this class.

## 10. How this was verified

Built and tested for real, not just reviewed:

- **Toolchain.** Temurin JDK 21.0.12.1, Android SDK platform 36 (`minorApiLevel`
  1) + build-tools 36.1.0, Gradle 9.4.1 (the wrapper's version).
- `./gradlew :imageSource:testDebugUnitTest` - **passes**, 6 tests, 0 failures,
  0 skipped. The tests drive the `CoverLoader` seam, so they are deterministic
  and offline.
- `./gradlew assembleDebug` - **passes** for the whole project. The resulting APK
  contains the `coil3.network.okhttp` classes *and*
  `META-INF/services/coil3.util.FetcherServiceLoaderTarget`, which is what makes
  section 3's "no explicit `OkHttpNetworkFetcherFactory` needed" claim true in
  the shipped artifact. The release build is not minified, so R8 cannot strip
  that service file.
- **Coil against OkHttp 5.x.** Gradle resolves Coil's `okhttp:4.12.0` up to
  `5.4.0` on the app classpath. A throwaway end-to-end test ran the real
  `ImageLoader` against a `HttpServer` on `127.0.0.1` with OkHttp forced to
  5.4.0: the request went out, Coil wrote entries into `filesDir/image_cache`,
  and no `NoSuchMethodError`/`NoClassDefFoundError` appeared - so the upgrade
  does not break the fetcher this module relies on.

**One environmental caveat.** A committed test cannot assert decoded pixels:
Robolectric's `ImageDecoder` shadow fails for a file-backed source
(`createSource(File)` throws `NullPointerException: ... "decoder" is null`),
which is exactly the path Coil's decoder takes. `BitmapFactory` decodes fine
under the same shadow, so this is a Robolectric gap, not a defect here - but it
is why the committed tests exercise the seam rather than the network. The
failure *is* handled correctly, which the throwaway test confirmed: it surfaced
as `CoverArt.Missing` plus one `W/ImageSource` line rather than a crash.
