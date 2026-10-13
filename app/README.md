# :app

The composition root. The only module allowed to see every other one, because it
is the only one that constructs them.

`NavidromeApplication` holds one `AppBackend` for the whole process, so the queue
and buffered audio survive an activity restart. `MainActivity` is the entry point;
it hands the backend's `MediaLibrary` and `Player` to `:ui`.

## The backend

`AppBackend` builds the two implementations and hands them to the ui. Nothing
else constructs its own dependencies.

- `:mediaLibrary` is real: `AppBackend` builds a `MediaRepository` and passes it
  to the ui. Credentials are baked into `BuildConfig` from `credentials.env` at
  build time (`app/build.gradle.kts`); that file is gitignored, so nothing secret
  is ever committed. Cover art and stream urls are part of this same object now -
  the `MediaRepository` wires `CoilMediaSources` internally, so `:app` no longer
  builds a separate image source.
- `:player` is real: a `PlayerController` over the same library, and the ui
  streams through ExoPlayer. It resolves the track's `AudioSource` through the
  opaque library, so it never imports `:mediaLibrary`.

Construction lives in `NavidromeApplication`, not `MainActivity`, so one backend
serves the whole process: playback and buffered art survive the activity being
recreated on rotation. The scope is the application's, because the queue outlives
any one screen.

Wire formats, URL building and anything else that only a real server has are
invisible through the interfaces.

`app/build.gradle.kts` declares the `Service` and foreground-service permissions
the media session needs (see `player/README.md`).
