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

`:player` is real too: `AppBackend` builds a `PlayerController` over whichever
library it picked, so the ui streams through ExoPlayer rather than a fake. It is
handed the library as an opaque `MediaLibrary` and resolves stream urls through
it, so it never imports `:mediaLibrary`. Against a configured server that is the
real thing end to end; the fallback is a dead end for audio only - the fake
library's stream urls point at nothing, so playback has nothing to fetch while
the queue itself stays real.

Construction lives in `NavidromeApplication`, not `MainActivity`, so one backend
serves the whole process: playback and buffered art survive the activity being
recreated on rotation. The scope is the application's, because the queue outlives
any one screen.

The two fakes:

- **`DummyMediaLibrary`** - a fixed library, the same on every run, over a
  `MutableStateFlow` so writes are visible. Long lists page, short lists do not,
  which mirrors what a real server would do. It is the fallback when no server is
  configured.
- **`DummyImageSource`** - draws its own covers instead of downloading them: a
  pastel square with the initials of the name, coloured from the cover art id.
  It also waits 60ms before answering, so the ui has to handle `CoverArt.Loading`
  and not just the happy path. It is the fallback when no server is configured; a
  configured app uses the real `CoilImageSource` instead.

The player used to be a third fake (`dummy/DummyPlayer.kt`, with a placeholder
tone in `PlaceholderAudio`/`Tone`): it advanced a clock through the rows and
`next()`ed on its own, and played a sine tone pitched by the track id. It is
gone - `:player` has a real implementation now, and keeping a second player meant
keeping two answers to "what does this queue do". Its few behaviours worth
remembering (laziness, queue-entry identity, active/passive pinning) are the
subject of `:player`'s own tests.

Wire formats, URL building and anything else that only a real server has are
deliberately absent: none of it is visible through the interfaces, so faking it
would teach the ui nothing.
