# :player

Implements `interfaces.Player`: playback and the queue, on Media3 / ExoPlayer.

## Queue

One flat list to the UI - current row, then the user's queued rows, then the rest
of the tracklist - so all three parts are one row type and one code path. The
split is here, not in the UI.

- **`activeQueue`** is what the user queued, played before the rest.
- **`passiveQueue`** is autoplay: the remainder of the tracklist, in its order.
  Dragging a row out of it into the active queue *pins* it - it becomes a track
  the user chose, plays before the rest, and stops following the tracklist order.
- **Lazy.** `passiveQueue` rows are `TrackListItem`s resolved through `fetch()`,
  so the queue is cheap to publish even for a tracklist that is not loaded.
- **No history.** Played tracks are not part of the snapshot; `previous()` walks
  back through what this module remembers internally.
- **Moves are ordered before the next `queue` emission.** The reorder UI animates
  against the list it was given, so a stale emission flickers.

## Notes

- **Position and duration come from the audio file,** not from `Track` metadata.
- **`STOPPED` is internal:** it is what happens when the queue runs out. There is
  no `stop()` - stopping is not something the UI asks for.
- Cover art comes from `ImageSource`, audio urls from `MediaLibrary`. Both arrive
  as `:interfaces` types, so this module never imports the modules implementing
  them.


# Implementation plan

**Status: the queue core, transport, scrobbling, the Media3 engine and the
`:app` wiring are built and tested on the JVM.** The media session / notification
/ artwork and the streaming cache are not built yet - see section 10. This
document is the build spec; section 11 records the review decisions.

### Built so far

| File | What it is |
|---|---|
| `QueueCore.kt` | flat `entries` + `currentIndex` + `activeSize`; never reads a row |
| `AudioEngine.kt` | the seam: `AudioRequest`, `AudioEngineEvent`, `AudioEngine` |
| `Media3AudioEngine.kt` | the real backend: one ExoPlayer, one item at a time, plus the `MediaSession` over it |
| `PlayerController.kt` | `interfaces.Player` and `MediaControls`: transport, queue ops, state, ticker |
| `MediaControls.kt` | the transport the session's buttons ask for |
| `SessionRoutingPlayer.kt` | `ForwardingPlayer` that turns session commands into `MediaControls` |
| `SessionRegistry.kt` | in-process hand-off of the live session to `PlayerSessionService` |
| `PlayerSessionService.kt` | `MediaSessionService` the system binds to (declared in `:app`) |
| `Scrobbler.kt` | reports a play at `min(50%, 1 minute)`, once per play |
| `PlayerControllerTest.kt`, `QueueCoreTest.kt`, `MediaControlsTest.kt` | JVM tests against a fake engine |

`:app`'s `AppBackend` builds `PlayerController` over whichever `MediaLibrary` it
picked, so the real player is what the ui runs against. The dummy player, its
placeholder tone and the `DummyBackend` it lived in are gone.

## 1. Scope

### In scope (first cut)

- `PlayerController` implementing `interfaces.Player`. **Built.**
- The queue core with the semantics in sections 4-5. **Built.**
- Real playback on Media3/ExoPlayer: **one `MediaItem` at a time, manual advance**
  (approved). The ExoPlayer playlist is never used, so laziness is preserved.
  **Built.**
- A `MediaSessionService` for notification / lock-screen / Bluetooth controls.
  `ImageSource` is used **only** to supply the notification artwork. **Not built
  yet** - section 10.
- Streaming `SimpleCache` + `CacheDataSource` (opportunistic LRU). **Not built
  yet** - section 10.
- Scrobbling, owned by this module. **Built.**
- JVM unit tests against a fake audio engine. **Built** (21 tests).

### Out of scope now, but tracked (section 10)

- `DownloadManager` + `DownloadBudgetManager` (30 GB, priority tiers, WorkManager,
  network policy TBD).
- Process-death state restoration (queue ids + index + position).
- Gapless playback / a native ExoPlayer playlist.

## 2. What still holds from context(2).txt

| Context document says | Verdict |
| --- | --- |
| UI talks only to `MediaLibrary` and `Player`; UI never does network I/O | Holds. Module rule. |
| `AudioSource` is gone; Player resolves the URL itself | Holds. `MediaLibrary.getAudioStreamUrl`. |
| Stream URL is synchronous and already credentialed | Holds. No suspend, no URL builder. |
| Player built on Media3/ExoPlayer; playback state is runtime data | Holds. |
| ExoPlayer in a `MediaSessionService`; session gives lock-screen controls | Holds (section 6.3): session + `PlayerSessionService`, driven by the custom queue. |
| `SimpleCache` + `CacheDataSource` LRU for streaming | TODO (section 10). |
| `DownloadManager` + 30 GB priority budget | TODO (section 10). |
| Queue + position survive process death | TODO (section 10). |
| Old `MediaLibrary` shape (`refresh(id)`, `audioSource()`, playlist mutation) | Superseded. Not touched. |
| Backend / Room / Paging / search / auth | Not this module (`:mediaLibrary`). |
| `ImageSource` implementation | Not this module (`:imageSource`). Use its interface only. |

## 3. Architecture

```
:app ──constructs──▶ PlayerController(context, library, scope)
                          │ implements interfaces.Player
                          ├─ QueueCore            pure queue list + currentIndex + activeSize
                          ├─ Scrobbler            threshold + once-per-track
                          └─ AudioEngine          internal seam, the ONLY Media3-aware part
                                  └─ Media3AudioEngine   ExoPlayer + MediaSession (+ SimpleCache)
                                  └─ FakeAudioEngine      JVM tests only
        PlayerSessionService : MediaSessionService
                          └─ hosts the MediaSession that PlayerController built
                             (in-process registry; see 6.3)
```

- `PlayerController` owns all policy. The Media3 surface is confined to
  `Media3AudioEngine` plus the session service.
- `QueueCore` is a plain, engine-free class: `List<TrackListItem>` + `currentIndex`
  + `activeSize` + `trackList`. Fully unit-testable without Android.
- `AudioEngine` is deliberately tiny: `load(uri, mediaId, title, artist, artwork)`,
  `play`, `pause`, `seekTo(ms)`, `positionMs`, `durationMs`, `release`, plus a
  listener for `stateChanged`, `ended`, `positionTick`. One real impl, one fake.

## 4. Internal queue model

The queue is **one flat list with a pointer**, not two lists (decision 7):

```
entries: MutableList<TrackListItem>   // play order, length known up front
currentIndex: Int                     // -1 when nothing has played
activeSize: Int                       // user-queued rows sitting just after currentIndex
trackList: TrackList                  // what the passive tail came from
```

Snapshot projection (what `queue: Flow<Queue>` emits):

```
current = entries.getOrNull(currentIndex)
active  = entries[currentIndex+1 .. currentIndex+activeSize]     (clamped)
passive = entries[currentIndex+1+activeSize .. entries.size]
```

- **Played rows stay in `entries`** (indices before `currentIndex`) and are simply
  left out of the snapshot. `currentIndex` is the pointer back into them. That list
  prefix *is* the history that `previous()` walks.
- **`TrackListItem` identity is preserved.** Entries stored are the exact instances
  the library handed over; resolved `Track`s are memoised per entry. The UI keys
  its rows by identity.
- **Lazy.** Only the entry that is about to play is `fetch()`ed. `passive` may be
  thousands long and is never resolved by this module. We rely only on the list's
  length, which `MediaLibrary.getTracks` already returns without loading rows.
  Be conservative: no prefetching of the tail, no resolving to compute the
  snapshot.

## 5. Operations

| `Player` method | Behaviour |
| --- | --- |
| `play(trackList, index)` | `library.getTracks(trackList).first()`; new current = `items[index]`; **keep the existing active queue**; passive = `items.drop(index+1)`; `currentIndex = 0`; `activeSize` = kept active count; reset history (prefix) and scrobbler; resolve current row; start engine. |
| `play()` | If current exists and paused: resume. If no current but the queue is non-empty: play its head (see queueAdd-with-empty). Else no-op. |
| `pause()` | Pause if there is a current track; no-op otherwise. |
| `next()` | If nothing after current: `STOPPED`, clear. Else `currentIndex++`; if `activeSize > 0` `activeSize--` (the row was a queued one); resolve + play. |
| `previous()` | If `currentIndex > 0`: `currentIndex--`; `activeSize++` (re-pin the track we came from, so `next()` returns to it); resolve + play from position 0. If `currentIndex == 0`: restart the current track (seek 0). If nothing current: no-op. |
| `seekTo(position)` | Clamp to `0..duration`; engine seek; refresh position. |
| `queueAdd(track)` | Wrap `track` as a one-track `TrackListItem`; insert at the end of the active section (`currentIndex+1+activeSize`); `activeSize++`. If nothing is current, it lands after the rows already waiting and does **not** start playing, so the order the user queued them in is the order they play. |
| `queueMove(from, to)` | Indices are the queue indices (current excluded). Reorder; move the active/passive boundary when the move crosses it (same arithmetic as `QueueRows` in `:ui`); publish the new snapshot synchronously. |
| `queueRemove(index)` | Remove `entries[currentIndex+1+index]`; `activeSize--` if it was active. Never the current row. |

### 5.1 Why `activeSize++` on `previous()`

`previous()` moves the pointer back one. The row we were playing is now the first
row after the new current. Bumping `activeSize` marks it as *user-pinned* rather
than autoplay, so the UI shows it under Next Up and `next()` consumes it back
straight away. Net effect: back-then-forward replays the identical track, and
`activeSize` returns to its original value. Walking back over genuine autoplay
rows pins each one in turn, which is intended (decision 6).

### 5.2 Active queue is persistent

Starting a new `trackList` does **not** clear the active queue: the user's queued
rows carry over and are placed directly after the new current track (decision 11).
Only running the whole queue dry clears everything.

### 5.3 Stop

When the queue runs out (`next()` with nothing left, or the last track ends) the
module goes `STOPPED`, clears entries, `currentIndex = -1`, `activeSize = 0`,
`trackList = Empty`, and `currentTrack` emits `null`. The UI hides the sheet on
`currentTrack == null` (`HomeScreen`), so no explicit stop API is needed.

## 6. Playback, session, artwork

### 6.1 Engine

- `AudioEngine` seam (section 3). `Media3AudioEngine` creates one `ExoPlayer`,
  built with `DefaultMediaSourceFactory` over a `CacheDataSource` (section 7).
- Every current-track change: resolve the `Track`, build a `MediaItem` with
  `mediaId = track.id`, `uri = library.getAudioStreamUrl(track.id)`, and
  `MediaMetadata` (title, artist, artwork), then `load(...)` and `play()`.
- **Manual advance**: the engine holds a single item. `ended` from the engine calls
  `next()`. No ExoPlayer playlist, no media-item index bookkeeping.
- Position is polled at **250 ms** while playing (decision 12) and refreshed
  immediately on play/pause/seek/transition.

### 6.2 State mapping

`state` is derived from the engine: `BUFFERING` while the engine is buffering,
`PLAYING` when ready and `playWhenReady`, `PAUSED` when ready and not,
`STOPPED` when idle/ended or the queue is empty. `duration` is the engine's media
duration (the audio file, per the module README), `ZERO` until known.

### 6.3 Media session and media controls

**Built.** The engine owns a `MediaSession` built over a `SessionRoutingPlayer`, a
`ForwardingPlayer` that forwards everything to the ExoPlayer except the transport:

- `play()` / `pause()` / `seekTo()` / `seekToNext(M)()` / `seekToPrevious(M)()`
  call `MediaControls`, implemented by `PlayerController`, so the notification,
  lock-screen and Bluetooth buttons move the *custom* queue instead of an empty
  ExoPlayer playlist.
- `getAvailableCommands()` is widened with `COMMAND_SEEK_TO_NEXT(_MEDIA_ITEM)` and
  `COMMAND_SEEK_TO_PREVIOUS(_MEDIA_ITEM)`. The engine holds a single `MediaItem`,
  so ExoPlayer would otherwise report there is nowhere to skip to and
  `DefaultMediaNotificationProvider` would omit the skip buttons.

Media3 1.11.1 removed `onPlay`/`onPause`/`onSeekTo`/`onSeekToNext`/
`onSeekToPrevious` from `MediaSession.Callback`, so routing happens at the
`Player` level (`SessionRoutingPlayer`) rather than in a session callback. The
`MediaSession` is built next to the ExoPlayer it drives, on the same thread.

`PlayerSessionService : MediaSessionService` (in `:player`, declared in `:app`)
returns that session from `onGetSession`. The service does not own the session;
the engine publishes it through an in-process holder (`SessionRegistry`) because
the app is single-process, and re-publishes it on `load`/`play`, so a service
that was stopped and started again finds it again. The engine clears it on
release, the side that owns the session's lifetime.

A `MediaSessionService` only builds the notification once a session is added,
which normally happens when a `MediaController` binds. Nothing binds here - the
app drives the player in-process - so the engine starts the service itself when
playback actually begins (`Player.Listener.onIsPlayingChanged(true)`), and the
service registers the published session from `onStartCommand`. Starting on
"playing" rather than `play()` means Media3 can always put the service in the
foreground when it posts the notification. The session also carries a
`setSessionActivity` pending intent so tapping the notification opens the app.

Manifest additions (edit to `:app`, approved and done): the `<service>` with the
`androidx.media3.session.MediaSessionService` action,
`foregroundServiceType="mediaPlayback"`, and `FOREGROUND_SERVICE`,
`FOREGROUND_SERVICE_MEDIA_PLAYBACK` (plus `POST_NOTIFICATIONS`) permissions.

**Still to do: artwork.** `ImageSource` is to be used here and nowhere else
(decision 10): when the current track changes, take
`imageSource.coverArt(track, size).first Ready`, compress to JPEG bytes and set
them as `MediaMetadata` artwork for the notification. Size is a constant
(notification-resolution, e.g. 512). A missing/loading cover leaves the artwork
unset; it never blocks playback. Until then the notification carries no cover.

## 7. Audio cache

`SimpleCache` in `context.cacheDir/player-audio` with a
`LeastRecentlyUsedCacheEvictor` capped at **256 MB**, wrapped by a
`CacheDataSource.Factory`, used by the `DefaultMediaSourceFactory`. This is the
opportunistic streaming/scrub-back cache only; the persistent download budget is a
separate future subsystem (section 10). The `SimpleCache` instance is a
process-wide singleton keyed by its directory, because Media3 requires one cache
per directory.

## 8. Scrobbling

- Owned here (decision 9); `MediaLibrary.scrobble(trackId, timestamp)`.
- Threshold: scrobble once per track occurrence when the playhead first reaches
  `min(50% of duration, 1 minute)`. Duration comes from the engine when known,
  else `Track.duration`. Once crossed, it does not fire again for that occurrence;
  a skip before the threshold, or a re-listen, does not scrobble twice.
- `timestamp = System.currentTimeMillis().milliseconds` (the interface wants a
  `Duration`; `MediaRepository` converts it with `inWholeMilliseconds`, matching
  Subsonic's millisecond `time`).
- Fired from the controller scope; failures are swallowed, since a failed scrobble
  must not disturb playback or surface to the UI.

## 9. Dependencies, build, cross-module touchpoints

`player/build.gradle.kts` has (versions go in the shared
`gradle/libs.versions.toml` - approved):

- `androidx.media3:media3-exoplayer` and `media3-session` (the session/controls,
  section 6.3); `media3-datasource` comes with the cache (section 7).
- `kotlinx-coroutines-core`.
- Test: `junit`, `kotlinx-coroutines-test`. The engine and `MediaSession` are not
  unit-tested - they need Android; the session's routing is checked through the
  `MediaControls` seam instead (`MediaControlsTest`).

Cross-module edits, both approved and done:

1. `gradle/libs.versions.toml` - the Media3 version + `media3-exoplayer` /
   `media3-session` aliases.
2. `:app` `AndroidManifest.xml` - the `<service>` and the `FOREGROUND_SERVICE` /
   `FOREGROUND_SERVICE_MEDIA_PLAYBACK` / `POST_NOTIFICATIONS` permissions.

### Build environment (installed in this sandbox)

- JDK 21 (Temurin) at `/opt/jdk21`.
- Android SDK at `/opt/android-sdk`: `platform-tools`, `platforms;android-36`,
  `platforms;android-36.1`, `build-tools;36.0.0`, `build-tools;36.1.0`; licenses
  accepted. `local.properties` sets `sdk.dir` (gitignored).
- Verified green: `./gradlew :app:assembleDebug` and
  `./gradlew :player:testDebugUnitTest :ui:testDebugUnitTest`.

Prefix every Gradle command with:

```
export JAVA_HOME=/opt/jdk21 ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=/opt/jdk21/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:$PATH
```

## 10. TODO / future work

Kept here deliberately so the deferred pieces are not forgotten.

1. ~~**Wire the real player into `:app`.**~~ **Done.** `AppBackend.player` is
   `PlayerController(context, mediaLibrary, scope)`; `DummyPlayer`, `DummyBackend`,
   `PlaceholderAudio`, `Tone` and their tests were deleted. One consequence to
   keep in mind: without a configured server the fake library's stream urls point
   at nothing, so playback has nothing to fetch and stays put - the queue is real
   either way.
2. **`DownloadManager` + `DownloadBudgetManager`.** Explicit, persistent,
   bounded (~30 GB), priority-tiered; WorkManager periodic + event-triggered
   (debounced); reads priority signals from `:mediaLibrary`, diffs desired vs.
   downloaded, `addDownload`/`removeDownload`; size from the server `size` field.
   Network conditions for downloading are still undecided.
3. **Process-death state restoration.** Persist ordered current-track ids +
   current index + position (dedicated small Room table or DataStore) separately
   from the metadata cache; restore into the engine on service/controller creation.
   The queue holds `TrackListItem`s, so restoring a usable queue needs the
   originating `TrackList` reference too - design that with care.
4. **Offline / unavailable-track signalling** in the player UI, once
   `:mediaLibrary` exposes the per-track availability signal (context doc).
5. **Gapless / native ExoPlayer playlist**, only if ever needed; it conflicts with
   the strict laziness rule, so it stays out unless required.
6. **MediaSession hardening**: if `MediaController` (out-of-process) is ever
   needed, revisit 6.3 - the in-process holder only works single-process.
7. ~~**`MediaSessionService` + media controls** (section 6.3).~~ **Done.**
   `PlayerSessionService` (in `:player`, declared in `:app`'s manifest) serves the
   engine's `MediaSession`; a `ForwardingPlayer` routes the transport into the
   custom queue and exposes the skip commands. The notification, lock-screen and
   Bluetooth controls work; **artwork is the remaining piece** (section 6.3).
8. **Streaming cache** (section 7): `SimpleCache` + `CacheDataSource` over the
   engine's data source, ~256 MB opportunistic LRU. The engine has a session now
   (6.3), so this can be wired without a second pass.

## 11. Review decisions (answered)

1. Scope: playback + queue now; future items listed in section 10.
2. May touch `:app` manifest for the `MediaSessionService` / permissions.
3. May add Media3 to `gradle/libs.versions.toml`.
4. ~~`:app` keeps `DummyPlayer` for now; not wired to the real controller.~~
   Superseded: the real `PlayerController` is wired into `:app` and the dummy is
   retired (section 10, item 1).
5. Install local toolchain and compile/test here.
6. `previous()` walks back internal history; going back re-pins the track that was
   playing so a following `next()` replays it (section 5.1).
7. Played rows do not leave the queue; `currentIndex` is a pointer into one list;
   they are hidden from the UI snapshot only.
8. Manual advance, single `MediaItem`; strict laziness, never resolve the passive
   tail.
9. Scrobbling owned here; threshold `min(50%, 1 min)`.
10. `ImageSource` used only for the media-session artwork.
11. `queueAdd` with nothing playing appends after the rows already waiting and
    does not start playback, so queued order is played in order; the active queue
    persists across a new `trackList`.
12. Cache + ticker: `SimpleCache` 256 MB; position poll 250 ms (sections 6.1, 7).
13. State restoration deferred (TODO 3).
14. Plan lives in this README.
