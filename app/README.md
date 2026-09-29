# :app

The composition root. The only module allowed to see every other one, because it
is the only one that constructs them.

It builds `MediaLibrary`, `ImageSource` and `Player`, wires them together, and
hands the result to `:ui`. Nothing else constructs its own dependencies.
`MainActivity.kt` is the entry point.

## The backend

`:mediaLibrary` is real: `AppBackend` constructs `MediaRepository` and hands it to
the ui. Credentials are baked into `BuildConfig` from `credentials.env` at build
time (`app/build.gradle.kts`), and that file is gitignored, so nothing secret is
ever committed.

`:imageSource` is real too: `AppBackend` builds a `CoilImageSource` over the same
`MediaRepository`, so covers are fetched from the server and cached on disk. It
is handed the library as an opaque `MediaLibrary` and only ever asks it for urls,
so it never imports `:mediaLibrary`.

`:player` is real too: `AppBackend` builds a `PlayerController` over the same
library, and the ui streams through ExoPlayer. It is handed the library as an
opaque `MediaLibrary` and resolves stream urls through it, so it never imports
`:mediaLibrary`.

Construction lives in `NavidromeApplication`, not `MainActivity`, so one backend
serves the whole process: playback and buffered art survive the activity being
recreated on rotation. The scope is the application's, because the queue outlives
any one screen.

Wire formats, URL building and anything else that only a real server has are
invisible through the interfaces.
