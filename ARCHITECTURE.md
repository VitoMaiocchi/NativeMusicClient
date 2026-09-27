# Architecture

Six Gradle modules. The dependency rule is enforced by the compiler, not by
convention: a module that is not declared as a dependency is not on the
classpath, so the import does not resolve.

## Layout

```
:app            root — composition + scratch (MainActivity.kt, debug.kt, res/)
:interfaces     contract hub — MediaLibrary, ImageSource, Player + data types
:mediaLibrary   implements MediaLibrary  (Subsonic / Navidrome networking)
:imageSource    implements ImageSource   (image loading + offline cache)
:player         implements Player        (playback + queue)
:ui             display only             (Compose screens)
```

Each module has a `README.md` with what belongs in it and the notes behind
its implementation. `:ui` has none.

## Allowed edges

| Module | May depend on |
| --- | --- |
| `:interfaces` | nothing |
| `:mediaLibrary` | `:interfaces` |
| `:imageSource` | `:interfaces` |
| `:player` | `:interfaces` |
| `:ui` | `:interfaces` |
| `:app` | everything |

Everything except `:app` may see **only** `:interfaces` — never a sibling. `:app`
is the one place allowed to see everything, because it is the composition root.

The edges live in each module's `build.gradle.kts`, which is why the rule holds
at compile time. Adding an import of a module that was not declared fails the
build:

```
:player  ->  import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.Subsonic
e: Forbidden.kt:3:40 Unresolved reference 'mediaLibrary'.
```

## Wiring order

```
mediaLibrary -> (nothing)
imageSource  -> mediaLibrary
player       -> mediaLibrary + imageSource
ui           -> all three
```

These are *runtime* links, not compile-time ones. Each implementation receives
the others as opaque `:interfaces` types (constructor parameters), so an
`ImageSource` can be handed a `MediaLibrary` without ever importing the module
that implements it. All three are constructed once in the root and wired
together there; nothing constructs its own dependencies.

`ui` additionally uses `MediaLibrary`'s raw URL accessors (`getImageUrl`,
`getAudioStreamUrl`) — it never sees the network or cache layers.

Expected TODO: move construction from `MainActivity` to `Application`, so
`Player` (and playback) survives activity recreation on rotation.

## IDE note

Android Studio's *Android* view lists one top-level node per Gradle module, so
each module's packages render under their own node instead of one shared tree.
Which modules it shows is read from `.idea/gradle.xml`, which is committed
here. A module missing from that `<set>` is invisible in Android view even
though it builds and syncs fine — add it there too, or its sources look like
they disappeared. This only affects the IDE; the Gradle build takes its module
list from `settings.gradle.kts` and is unaffected.
