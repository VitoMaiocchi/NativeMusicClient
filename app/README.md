# :app

The composition root. The only module allowed to see every other one, because it
is the only one that constructs them.

It builds `MediaLibrary`, `ImageSource` and `Player`, wires them together, and
hands the result to `:ui`. Nothing else constructs its own dependencies.
`MainActivity.kt` is the entry point; `debug.kt` is scratch work.

## The backend

`:mediaLibrary` is real: `AppBackend` constructs `MediaRepository` and hands it to
the ui whenever a server is configured, and the ui is built and run against it.
Credentials are baked into `BuildConfig` from `credentials.env` at build time
(`app/build.gradle.kts`), and that file is gitignored, so nothing secret is ever
committed.

Without credentials - a fresh checkout, or CI - there is no server to talk to, so
the fake library stands in and the app still runs. Which one is used is the only
decision the root makes; both are hidden behind `MediaLibrary`, so nothing in
`:ui` knows the difference.

`:imageSource` is real too: whenever a server is configured, `AppBackend` builds
a `CoilImageSource` over the same `MediaRepository`, so covers are fetched from
the server and cached on disk. It is handed the library as an opaque
`MediaLibrary` and only ever asks it for urls, so it never imports
`:mediaLibrary`. The fallback is where the two have to agree: against the fake
library there are no real urls to fetch, so `DummyImageSource` still stands in
there and the app keeps its drawn covers.

`:player` has no real implementation yet, so `dummy/` still stands in for it. It
is fake *behind the interface*: the real `MediaRepository` is handed to it as an
opaque `MediaLibrary`, and it neither knows nor cares that it talks to a server.

Construction lives in `NavidromeApplication`, not `MainActivity`, so one backend
serves the whole process: playback and buffered art survive the activity being
recreated on rotation. The scope is the application's, because the queue outlives
any one screen.

The three fakes:

- **`DummyMediaLibrary`** - a fixed library, the same on every run, over a
  `MutableStateFlow` so writes are visible. Long lists page, short lists do not,
  which mirrors what a real server would do. It is the fallback when no server is
  configured, and what `DummyBackend` wires for the pure-JVM tests.
- **`DummyImageSource`** - draws its own covers instead of downloading them: a
  pastel square with the initials of the name, coloured from the cover art id.
  It also waits 60ms before answering, so the ui has to handle `CoverArt.Loading`
  and not just the happy path. It is the fallback when no server is configured; a
  configured app uses the real `CoilImageSource` instead.
- **`DummyPlayer`** - no stream, so it advances a clock through the track list and
  `next()`s on its own, and hands each track to `PlaceholderAudio` for a looping
  sine tone pitched by the track id (`Tone`, in `Tone.kt`). The rows just behind
  the current one are the ones the user queued and the rest are autoplay, as the
  `Queue` type says; playing a queued row leaves the other queued rows queued
  instead of pulling autoplay rows in behind the user's back. A queue entry is
  the same object each time it is read, so the ui can tell rows apart by identity. Sound is the one place
  a fake cannot be pure data; `PlaceholderAudio` swallows every failure, because
  a device with no audio output must not take the ui down with it.
  The queue is kept as rows, not resolved tracks: only the row that has to play
  is read, so tapping a track in a list of thousands starts one row and not the
  whole tail behind it. Skips read one row each as playback reaches them.

Wire formats, URL building and anything else that only a real server has are
deliberately absent: none of it is visible through the interfaces, so faking it
would teach the ui nothing.
