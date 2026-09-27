# :mediaLibrary

Implements `interfaces.MediaLibrary`: the library catalog, its metadata and its
persistent cache, read from Subsonic / Navidrome.

Networking lives in `network/subsonic` and `network/navidrome`. The two are
separate wire formats for the same data; both map into the `:interfaces` types
here, not in the callers.

## Notes

- **Complete types.** `:interfaces` has no nullables, so a server item that
  cannot be described completely is dropped here rather than passed on. That
  includes cover art: the server reports "no art" as an empty id, and the domain
  type has no way to say so.
- **Credentials.** `getImageUrl` and `getAudioStreamUrl` must not leak the
  password. The urls have to stay loadable by Coil and ExoPlayer, so the
  credential has to be present but not the raw password - Subsonic's salted
  token (`t=` plus `s=`) in place of plaintext `p=`. Until that swap is made in
  `Subsonic.url()`, every url these return puts the user's password into logs,
  image and audio cache indexes, and crash reports that record urls.
- **Caching.** Everything except search is cached and can be re-read with one of
  the `refresh` overloads. Search is not cached, so it has none.
