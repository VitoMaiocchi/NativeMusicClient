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
- **Those urls carry credentials,** so the `ImageLoader` must not log them.
- **A permanent cache means `filesDir`, not `cacheDir`** - anything under
  `cacheDir` can be evicted by the system. Caching every cover of a large
  library is unbounded real user storage, so the prefetch policy needs a bound
  that is not "all of it".
- **A failed request throws** on the returned `Flow`, which terminates it;
  `CoverArt.Loading` and `CoverArt.Missing` are ordinary values, because the UI
  has to keep drawing either way.
