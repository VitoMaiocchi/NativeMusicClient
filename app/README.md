# :app

The composition root. The only module allowed to see every other one, because it
is the only one that constructs them.

It builds `MediaLibrary`, `ImageSource` and `Player`, wires them together, and
hands the result to `:ui`. Nothing else constructs its own dependencies.
`MainActivity.kt` is the entry point; `debug.kt` is scratch work.

Expected TODO: move construction from `MainActivity` to an `Application`, so
`Player` and playback survive activity recreation on rotation.
