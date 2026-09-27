# Structure

```
MainActivity.kt, debug.kt   root: composition + scratch. May use anything.
interfaces/                 contracts + types. Depends on nothing internal.
imageSource/                implements ImageSource
mediaLibrary/               implements MediaLibrary
player/                     implements Player
ui/                         display only, driven by MainActivity
```

`interfaces/` is a hub. Implementations and `ui` may use **only** `interfaces` —
never each other. `MainActivity` is the one place allowed to see everything.

Dependencies are a fixed order:

```
mediaLibrary -> (nothing)
imageSource  -> mediaLibrary
player       -> mediaLibrary + imageSource
ui           -> all three
```

Each implementation receives the others as opaque `interfaces` types. All three
are created once in `MainActivity` and wired together there; nothing constructs
its own dependencies.

Expected TODO: move construction from `MainActivity` to `Application`, so
`Player` (and playback) survives activity recreation on rotation.
