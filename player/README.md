# :player

Implements `interfaces.Player`: playback and the queue, on Media3 / ExoPlayer.

## The class

```kotlin
class PlayerController internal constructor(
    library: MediaLibrary,
    scope: CoroutineScope,
    engineFactory: (MediaControls) -> AudioEngine,
) : Player, MediaControls

// The real thing, built by :app:
PlayerController(context, library, scope)   // uses Media3AudioEngine
```

The public `(context, library, scope)` constructor builds the one real engine.
Tests use the `internal` constructor with a fake `AudioEngine`, which is what
lets the whole queue and transport be verified on the JVM with no device.

## Queue

The queue is the player's, not ExoPlayer's. `interfaces.Queue` is two `LazyList`s
of tracks plus the current one:

- **`activeQueue`** is what the user queued, played before the rest.
- **`passiveQueue`** is autoplay: the remainder of the tracklist, in its order.
- **`current`** is the playing track (or the one about to play), separate from
  both lists.
- **Lazy.** A `passiveQueue` row is an `Entry<Track>` from the tracklist; only the
  row about to play is ever resolved. A fifty-thousand-row tail costs one segment,
  not fifty thousand rows. Moving a row out of the passive queue into the active
  queue *pins* it - it becomes a track the user chose and stops following the
  tracklist order.
- **No history in the snapshot.** Played tracks are not part of the queue the UI
  sees; `previous()` walks back through what this module remembers internally.
- **Moves are published synchronously**, so the reorder UI never animates against
  a stale emission.

Internally `QueueCore` stores **runs**, not rows:

```
segments:  [ active ][ passive ]   // everything after the current row
              ^activeSize
history:   [ already played ]
current:   the track that is playing
```

A segment is either a `RunSegment` (a window into a `LazyList` the library
handed over) or a `ResolvedSegment` (a single track already in hand, which is what
`queueAdd` creates). Splitting, moving and coalescing happen on segment
boundaries, so an edit touches a handful of segments rather than the list. An
`entryCache` keyed by `(origin, index)` hands the same `Entry` back for the same
row, so a row keeps its identity across edits.

## Operations

| `Player` method | Behaviour |
| --- | --- |
| `play(trackList, index)` | `library.getList(trackList).first()`; start the list at `index`; **keep the existing active queue** (it rides along after the new current row); rows before `index` are dropped; history resets; the picked row is resolved and started. A newer command during the resolve cancels it (see *generation*). |
| `play()` | If nothing is current, make the head of the queue current and start it. If something is current and paused, resume. |
| `pause()` | Pause if there is a current track; no-op otherwise. |
| `next()` | If nothing is current, `play()`. Else step one row; at the end of the queue, stop and clear. |
| `previous()` | Walk back one row if there is history: the row being left is re-pinned into the queued section, so back-then-forward replays the same track. At the first track, seek to 0. If nothing is current, no-op. |
| `seekTo(position)` | Clamp to `0..duration`; engine seek; refresh position. |
| `queueAdd(track)` | Wrap `track` as a single-row segment and insert it at the end of the active section. If nothing is current it lands after the rows already waiting and does **not** start playing, so queued order is played order. |
| `queueMove(from, to)` | Queue indices (current excluded). Reorder; move the active/passive boundary when the move crosses it; publish a new snapshot synchronously. |
| `queueRemove(index)` | Drop a queue row; never the current one. |

### Generation guard

Every command that changes what should play bumps a `generation` counter. A row
resolve that finishes after a newer command is dropped, so a slow fetch cannot
resurrect the track the user already skipped past.

## Notes

- **Position and duration come from the audio file,** not from `Track` metadata.
  The ticker polls the engine every 250 ms while playing
  (`POSITION_POLL_MS`) and refreshes immediately on play/pause/seek/transition.
- **`STOPPED` is internal:** it is what happens when the queue runs out. There is
  no `stop()` - stopping is not something the UI asks for. When the queue runs out
  the core is cleared and `currentTrack` emits `null`; the UI hides the sheet on
  that.
- Cover art comes from `MediaLibrary.coverArt`, audio from
  `MediaLibrary.audioSource`. Both arrive as `:interfaces` types, so this module
  never imports the modules implementing them.

## Architecture

```
:app ──constructs──▶ PlayerController(context, library, scope)
                          │ implements interfaces.Player + MediaControls
                          ├─ QueueCore            segments + activeSize + history + current
                          ├─ Scrobbler            threshold + once-per-play
                          └─ AudioEngine          internal seam, the ONLY Media3-aware part
                                  └─ Media3AudioEngine   ExoPlayer + MediaSession
                                  └─ FakeAudioEngine     JVM tests only
        PlayerSessionService : MediaSessionService
                          └─ serves the MediaSession the engine published (SessionRegistry)
```

- `PlayerController` owns all policy. The Media3 surface is confined to
  `Media3AudioEngine` plus the session service.
- `QueueCore` is a plain, engine-free class: segments + `activeSize` + `history`
  + `current` + `trackList`. Fully unit-testable without Android.
- `AudioEngine` is deliberately tiny: `events`, `positionMs`, `durationMs`,
  `load(AudioRequest)`, `play`, `pause`, `seekTo(ms)`, `release`. `AudioRequest`
  carries `mediaId`, `uri`, `title`, `artist`, `durationMs`; events are
  `Buffering`, `Ready`, `Ended` and `Failed`. One real impl, one fake.

## Playback, session, media controls

- `Media3AudioEngine` creates one `ExoPlayer` and loads **one `MediaItem` at a
  time**: `mediaId = track.id`, `uri = (library.audioSource(track) as?
  AudioSource.Network)?.url.orEmpty()`, `MediaMetadata(title, artist)`. Only the
  network case is handled: the source is always a url. The ExoPlayer playlist is
  never used, so the laziness above holds. A track ending emits `Ended`, which the
  controller turns into `next()` (manual advance).
- The engine owns a `MediaSession` built over a `SessionRoutingPlayer`, a
  `ForwardingPlayer` that forwards everything to the ExoPlayer except the
  transport. `play()` / `pause()` / `seekTo()` / `seekToNext()` /
  `seekToPrevious()` become `MediaControls` calls implemented by
  `PlayerController`, so the notification, lock-screen and Bluetooth buttons move
  the *custom* queue instead of an empty ExoPlayer playlist.
  `getAvailableCommands()` is widened with the previous/next commands: the engine
  holds a single item, so ExoPlayer would otherwise report there is nowhere to
  skip to and the notification's skip buttons would not appear.
- Media3 1.11.1 removed `onPlay`/`onPause`/`onSeekTo`/`onSeekToNext`/
  `onSeekToPrevious` from `MediaSession.Callback`, so routing happens at the
  `Player` level (`SessionRoutingPlayer`) rather than in a session callback.
- `PlayerSessionService : MediaSessionService` (in `:player`, declared in `:app`)
  returns that session from `onGetSession`. The service does not own the session;
  the engine publishes it through an in-process holder (`SessionRegistry`) because
  the app is single-process, re-publishing on `load`/`play` so a service that was
  stopped and started again finds it again. The engine clears it on `release`.
- A `MediaSessionService` only builds the notification once a session is added,
  which normally happens when a `MediaController` binds. Nothing binds here (the
  app drives the player in-process), so the engine starts the service itself when
  playback actually begins (`onIsPlayingChanged(true)`), and the service registers
  the published session from `onStartCommand`. Starting on "playing" rather than
  `play()` means Media3 can always put the service in the foreground when it posts
  the notification. The session also carries a `setSessionActivity` pending intent
  so tapping the notification opens the app.
- The `:app` manifest declares the `<service>` with the
  `androidx.media3.session.MediaSessionService` action and
  `foregroundServiceType="mediaPlayback"`, plus the `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK` and `POST_NOTIFICATIONS` permissions.

## State mapping

`state` is derived from the engine: `BUFFERING` while the engine is buffering,
`PLAYING` when ready and `playWhenReady`, `PAUSED` when ready and not, `STOPPED`
when idle/ended or the queue is empty. A playback failure holds the current track
in `PAUSED` rather than tearing the queue down over one bad url. `duration` is the
engine's media duration (the audio file), `ZERO` until known.

## Scrobbling

- Owned here; `MediaLibrary.scrobble(track, timestamp)`.
- Threshold: scrobble once per play when the playhead first reaches
  `min(50% of duration, 1 minute)`. Once crossed it does not fire again for that
  play; a skip before the threshold, or a re-listen, does not scrobble twice.
- `timestamp = System.currentTimeMillis().milliseconds` (the interface wants a
  `Duration`; the repository converts it with `inWholeMilliseconds`, matching
  Subsonic's millisecond `time`).
- Fired from the controller scope; failures are swallowed, since a failed scrobble
  must not disturb playback or surface to the UI.

## Build and tests

`player/build.gradle.kts` depends on `androidx.media3:media3-exoplayer` and
`media3-session` (version `1.11.1`, in `gradle/libs.versions.toml`),
`kotlinx-coroutines-core`, and for tests `junit` and `kotlinx-coroutines-test`.
The engine and `MediaSession` need Android and are not unit-tested; the session's
routing is checked through the `MediaControls` seam instead.

`./gradlew :player:testDebugUnitTest` passes: 33 JVM tests against the fake engine
(`PlayerControllerTest` 16, `PlayerResilienceTest` 7, `QueueCoreTest` 7,
`MediaControlsTest` 3).

## Not built yet

- **Notification artwork.** `MediaLibrary.coverArt` is to be used here and
  nowhere else: when the current track changes, take
  `library.coverArt(track, size).first { it is CoverArt.Ready }`, compress to
  JPEG bytes and set them as the notification's `MediaMetadata` artwork. A
  missing/loading cover leaves the artwork unset; it never blocks playback. Until
  then the notification carries no cover.
- **Streaming cache.** `SimpleCache` + `CacheDataSource` over the engine's data
  source (~256 MB opportunistic LRU) so scrubbing back replays from disk. The
  `media3-datasource` dependency and the cache directory still have to be added.
- **Download / offline budget** and **process-death state restoration** (persist
  ordered current-track ids + index + position).
