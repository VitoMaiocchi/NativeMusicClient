# Architecture

The build is a composite: five top-level modules (`:app`, `:interfaces`,
`:mediaLibrary`, `:player`, `:ui`) plus five subprojects under `:mediaLibrary`.
The dependency rule is enforced by the compiler, not by convention: a module
that is not declared as a dependency is not on the classpath, so the import does
not resolve.

## Layout

```
:app                          root — composition (AppBackend, NavidromeApplication, MainActivity, res/)
:interfaces                   contract hub — MediaLibrary, Player + data types
:mediaLibrary                 implements MediaLibrary (composition root of the subtree)
  :mediaLibrary:interfaces      domain rows + LocalLibrary/RemoteLibrary/MediaSources seams
  :mediaLibrary:network         RemoteLibrary over Subsonic + Navidrome
  :mediaLibrary:database        LocalLibrary over a synchronous SQLite cache
  :mediaLibrary:library         MediaLibrary over the seams; paging + lazy lists
  :mediaLibrary:mediaSources    MediaSources over Coil (covers) + stream url (audio)
:player                       implements Player        (Media3 / ExoPlayer + queue)
:ui                           display only             (Compose screens)
```

Each module has a `README.md` with what belongs in it and the notes behind its
implementation. `:ui` has none.

## Allowed edges

| Module | May depend on |
| --- | --- |
| `:interfaces` | nothing |
| `:mediaLibrary:interfaces` | `:interfaces` |
| `:mediaLibrary:network` | `:mediaLibrary:interfaces` |
| `:mediaLibrary:database` | `:mediaLibrary:interfaces` |
| `:mediaLibrary:library` | `:interfaces`, `:mediaLibrary:interfaces` |
| `:mediaLibrary:mediaSources` | `:interfaces`, `:mediaLibrary:interfaces` |
| `:mediaLibrary` | `:interfaces` + the five `:mediaLibrary:*` subprojects |
| `:player` | `:interfaces` |
| `:ui` | `:interfaces` |
| `:app` | everything |

Everything except `:app` may see **only** `:interfaces` - and, inside
`:mediaLibrary`, its own internal subprojects. `:app` is the one place allowed to
see everything, because it is the composition root.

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
player       -> mediaLibrary
ui           -> the interfaces
app          -> mediaLibrary + player + ui
```

`:mediaLibrary:mediaSources` is not wired from `:app`: the `MediaRepository`
composition root builds `CoilMediaSources` itself, passing the remote's url
builders as plain functions, so the module never imports `:network` or
`:library`.

These are *runtime* links, not compile-time ones. Each implementation receives
the others as opaque `:interfaces` types (constructor parameters), so a
`PlayerController` is handed a `MediaLibrary` without ever importing the module
that implements it. Both are constructed once in `:app` and wired together there;
nothing constructs its own dependencies. `NavidromeApplication` holds the
resulting `AppBackend` for the whole process, so the queue and playback outlive
an activity recreation.

`ui` talks only to `MediaLibrary` and `Player` - it never does network I/O and
never sees a cache, a protocol or a playback internal.

## IDE note

Android Studio's *Android* view lists one top-level node per Gradle module, so
each module's packages render under their own node instead of one shared tree.
Which modules it shows is read from `.idea/gradle.xml`, which is committed
here. A module missing from that `<set>` is invisible in Android view even
though it builds and syncs fine - add it there too, or its sources look like
they disappeared. This only affects the IDE; the Gradle build takes its module
list from `settings.gradle.kts` and is unaffected.
