# Playback - Type III

This is a Type III module. All code in here is AI written and may be rewritten at will.
Every file must carry the Type III header from the top level README and no other comments.
Do not edit this README, any interface or the AndroidManifest service declaration.

## What to implement

`ExoPlayerPlayer` and `PlaybackService` in `ch.vitomaiocchi.navidromeclient.player.playback`.
`ExoPlayerPlayer` implements the top level `Player` (`:interfaces`) using `MediaLibrary`,
`PlayerQueue` and `PlayerStore`. Read `Player` (its requirements comment is binding), `MediaLibrary`,
`PlayerQueue`, `PlayerStore`, `Queue`, `Progress` and `AudioSource` first.

The signatures are fixed and must not change:

```kotlin
class ExoPlayerPlayer(context: Context, library: MediaLibrary, queue: PlayerQueue, store: PlayerStore) : Player
class PlaybackService : MediaSessionService()
```

`ExoPlayerPlayer` is created once in `Application.onCreate` on the main thread and lives as long as the
process. It owns the ExoPlayer and the MediaSession. `PlaybackService` only exposes the session to the system.

## Libraries

All available in this module, do not add others:

- `androidx.media3:media3-exoplayer`: `ExoPlayer`, `DefaultLoadControl`, `DefaultMediaSourceFactory`.
- `androidx.media3:media3-datasource`: `DefaultDataSource`, `DefaultHttpDataSource`, `ResolvingDataSource`,
  `cache.SimpleCache`, `cache.CacheDataSource`, `cache.LeastRecentlyUsedCacheEvictor`.
- `androidx.media3:media3-database`: `StandaloneDatabaseProvider` (for `SimpleCache`).
- `androidx.media3:media3-session`: `MediaSession`, `MediaSessionService`, `MediaController`, `SessionToken`.
- `androidx.media3:media3-common`: `MediaItem`, `MediaMetadata`, `ForwardingPlayer`, `util.BitmapLoader`.
  Guava (`ListenableFuture`, `SettableFuture`, `Futures`) comes with media3.
- `kotlinx-coroutines-android`: `Handler.asCoroutineDispatcher()`.

## Threading (most important)

Past versions of this player were slow because state was copied between layers and every step hopped
between threads. This design has exactly one thread and one timeline.

- One `HandlerThread("player", Process.THREAD_PRIORITY_AUDIO)`, started in the constructor.
  `handler = Handler(thread.looper)`, `dispatcher = handler.asCoroutineDispatcher()`,
  `scope = CoroutineScope(SupervisorJob() + dispatcher)`.
- ExoPlayer, the MediaSession, the queue, the store calls and all state live on this thread.
  ExoPlayer is built with `setLooper(thread.looper)` inside the first `handler.post`.
- Every public `Player` method only does `handler.post { ... }` and returns. Never block the caller
  (the UI thread). Never `runBlocking` on the main thread.
- The public `StateFlow`s are `MutableStateFlow`s created in the constructor with sensible initial values,
  and are only written from the player thread.
- `PlayerQueue` is not thread safe: only touch it on the player thread.
- Collect library flows (`connection`, `offlineTracks`, lists) in `scope`. Their IO runs inside the
  library on other dispatchers; the player thread only receives the results.

## One timeline: ExoPlayer playlist

ExoPlayer's own playlist is the only playback timeline. There is no second copy for the session
(no `SimpleBasePlayer`, no wrapper state).

- The ExoPlayer playlist always is `[current] + queue.upcoming(4, isPlayable)`. This gives gapless
  playback and preloading of the next track for free.
- `MediaItem.mediaId = uid.toString()`. Build MediaItems once per uid and keep them in a
  `HashMap<Long, MediaItem>` (drop entries that left the playlist).
- `isPlayable(track) = library.connection.value == ONLINE || track.id in library.offlineTracks.value`.
- `sync()` runs after every queue mutation, on the player thread:
  - If the current uid differs from ExoPlayer's current `mediaId`: `setMediaItems(desired, 0, 0)` and `prepare()`.
    This is the only case that may interrupt playback.
  - Otherwise only fix what comes after the current item: compare the uids after the current index with the
    desired upcoming uids, keep the common prefix, `removeMediaItems` the rest and `addMediaItems` the missing ones.
    Remove items before the current index. Never call `setMediaItems` when only upcoming items changed.
  - Then publish `queue.queue` to the `queue` StateFlow and call `store.saveQueue(queue.save())`.
- Natural transition (`onMediaItemTransition` with reason `AUTO` or `SEEK`): call `queue.advance(isPlayable)`.
  If the new current uid equals ExoPlayer's new current `mediaId` everything is in place, just `sync()` to append
  the next upcoming item. If not (a race), `sync()` resets to the queue's current.

## MediaItems and the data source chain

- `MediaItem.Builder().setMediaId(uid).setUri("navidrome://track/" + track.id).setCustomCacheKey(track.id)`
  and `MediaMetadata` with title, artist, `durationMs` and `artworkUri = "navidrome-cover://" + track.coverArt`.
- Data source, built once:
  `ResolvingDataSource.Factory(DefaultDataSource.Factory(context, CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(http)), resolver)`
  with `http = DefaultHttpDataSource.Factory().setConnectTimeoutMs(8_000).setReadTimeoutMs(15_000).setAllowCrossProtocolRedirects(true)`.
  `DefaultDataSource` sends `file://` to the file system (offline files are never copied into the cache) and
  `http(s)` through the cache.
- The resolver maps `navidrome://track/<id>` to `library.audioSource(track)`: `File` -> `Uri.fromFile`,
  `Network` -> the url plus its headers (`dataSpec.withUri(...).withAdditionalHeaders(...)`), `Failed` -> throw `IOException`.
  It runs on ExoPlayer's loading thread, not on the player thread, so `runBlocking` with a 10 second timeout is
  acceptable there (`audioSource` is a fast lookup). Keep the `DataSpec.key` (the cache key is the track id,
  so cached audio is found even when the URL changes and while offline).
- `cache = SimpleCache(File(context.cacheDir, "audio"), LeastRecentlyUsedCacheEvictor(300 MB), StandaloneDatabaseProvider(context))`.
  Only one `SimpleCache` may exist per directory per process: hold it in a lazily created singleton.
  This is the "small audio cache" from the requirements.

## ExoPlayer setup

```kotlin
ExoPlayer.Builder(context)
    .setLooper(thread.looper)
    .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
    .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
    .setHandleAudioBecomingNoisy(true)
    .setWakeMode(C.WAKE_MODE_NETWORK)
    .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(30_000, 120_000, 1_000, 2_000).build())
    .build()
```

`handleAudioFocus = true` pauses for calls and other apps. `WAKE_MODE_NETWORK` keeps CPU and Wi-Fi awake while
playing in the background (the manifest has `WAKE_LOCK`).

## Player methods

- `play(trackList, index, track)`: starts `track` immediately, without waiting for the list.
  `queue.play(trackList, index, track, emptyList(), hasMore = true)`, `sync()`, `exo.play()`.
  Then load the window in a job (cancel the previous one): `library.getList(trackList).first()`, check that
  `snapshot[index]` is `track` (if not, search the id within ±50 of index and continue after it), then await the
  tracks `index + 1 until index + 101` (`peek()` first, else `observe().first { it != null }`, page by page) and
  `queue.appendContext(tracks, hasMore = end < snapshot.size)`, `sync()`.
- `play()` / `pause()`: `exo.play()` / `exo.pause()`. `play()` with an idle or ended player calls `prepare()` first.
- `next()`: `queue.advance(isPlayable)`. If ExoPlayer's next item has the new current uid, `exo.seekToNextMediaItem()`
  (keeps the preloaded buffer), else `sync()`.
- `previous()`: if the position is above 3 seconds `seekTo(0)`. Else if `queue.previous()` then `sync()`, else `seekTo(0)`.
- `seekTo(position)`: `exo.seekTo(ms)`.
- `queueAdd`, `queueMove`, `queueRemove`, `skipTo`: the queue call, then `sync()`. For `skipTo`, `exo.play()` if it was playing.
- `extendQueue()`: if `passiveHasMore` and no extension is running, load the next 100 tracks starting at
  `queue.contextNext` exactly as in `play`. Check `snapshot[contextNext - 1].id == contextAnchor`; if not, search the
  anchor within ±50 and continue after it; if not found continue at `contextNext`. Call it automatically when fewer
  than 20 passive items are left.

## Offline and errors

- Collect `library.connection` and `library.offlineTracks`. On a change, `sync()` (the playable upcoming items change).
- `onPlayerError`: if the current track is not playable any more (offline), `queue.advance(isPlayable)` and `sync()`;
  the skipped track stays in the queue. Online network errors: retry once with `prepare()` after 2 seconds, then
  advance. If nothing is playable, pause and keep the queue.
- When the queue has nothing left, ExoPlayer ends: state `STOPPED`, `current` stays.

## Published state

- `state`: `BUFFERING` if `playbackState == STATE_BUFFERING && playWhenReady`, `PLAYING` if `isPlaying`,
  `STOPPED` if idle or ended, else `PAUSED`.
- `currentTrack`: `queue.queue.current?.track`.
- `progress`: `Progress(position = exo.currentPosition, duration = exo.duration (or track.duration while unknown),
  measuredAt = SystemClock.elapsedRealtime(), playing = exo.isPlaying)`. Published only on events:
  `onIsPlayingChanged`, `onPositionDiscontinuity`, `onMediaItemTransition`, `onPlaybackStateChanged`,
  `onPlaybackParametersChanged`, and after seeks. Never on a timer: the UI extrapolates the position itself.
- `queue`: published in `sync()`.

## MediaSession, notification and service

The system notification and lock screen controls come from Media3. Do not build notifications by hand.

- On the player thread create a `ForwardingPlayer` around the ExoPlayer that overrides `seekToNext`,
  `seekToNextMediaItem`, `seekToPrevious`, `seekToPreviousMediaItem` to call this class's `next()`/`previous()`
  logic, and `getAvailableCommands` to always include `COMMAND_SEEK_TO_NEXT` and `COMMAND_SEEK_TO_PREVIOUS`.
  It holds no state.
- `MediaSession.Builder(context, forwardingPlayer).setBitmapLoader(CacheBitmapLoader(CoverBitmapLoader(library)))`
  `.setSessionActivity(PendingIntent for context.packageManager.getLaunchIntentForPackage(context.packageName))`.
- `CoverBitmapLoader` implements `androidx.media3.common.util.BitmapLoader`: for `navidrome-cover://<id>` it returns
  `library.coverArt(id, 512)` (`peek()` or the first non-null of `observe()`). Covers are hardware bitmaps: return
  `bitmap.copy(Bitmap.Config.ARGB_8888, false)` because notifications can not use hardware bitmaps.
  `Missing` fails the future.
- Put the session into an internal holder object (`@Volatile var session: MediaSession?`) of this module.
- `PlaybackService.onGetSession` returns the holder's session. `onTaskRemoved`: if the player is not playing,
  `stopSelf()`. The service never releases the session or the player; it does not own them.
- The service must be bound for Media3 to promote it to a foreground service while playing. After the session exists,
  connect a `MediaController` to the service once:
  `MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).setApplicationLooper(thread.looper).buildAsync()`
  and keep the controller referenced (do not use it for commands). From then on Media3 starts the foreground service
  with the notification when playback starts and lets it go when paused. This is what keeps playback running in the background.

## Scrobbling

Must not depend on anyone collecting `progress`.

- Track the played time of the current queue item with `SystemClock.elapsedRealtime()` on `onIsPlayingChanged`
  and transitions (no polling).
- Schedule a `handler.postDelayed` for the remaining time to reach `min(duration / 2, 4 minutes)`; cancel and
  reschedule on pause, seek and transitions. When it fires, scrobble once per uid:
  `library.scrobble(track, System.currentTimeMillis().milliseconds)` launched in a separate `Dispatchers.IO` scope.

## Persistence

- Queue: `store.saveQueue(queue.save())` in `sync()`.
- Playback: `store.savePlayback(PersistedPlayback(currentUid, position, playing))` on pause, transition and seek,
  and every 10 seconds while playing (`handler.postDelayed`, stopped while paused).
- Restore: the first runnable posted to the player thread does `runBlocking { store.load() }` (on the player thread,
  never on Main; `load` is fast), `queue.restore`, `sync()` without playing, and seeks to the saved position if
  `currentUid` matches. Never start playback automatically after a restart. Because it is the first runnable,
  every later command sees the restored queue.

## Performance

- Nothing in here runs on the main thread except `handler.post` and reading StateFlows.
- No timers except the scrobble deadline and the 10 second position save. No progress ticking.
- The ExoPlayer playlist has at most 5 items: the session timeline stays tiny and cheap to update.
- `isPlayable` is two reads of `StateFlow.value` and a set lookup.
- `setMediaItems` only when the current item changes. Everything else is incremental.
- Do not collect `progress` or `queue` internally; they are outputs only.

## Testing

The ExoPlayer and session parts need a device. Keep the window loading (anchor check, page awaiting) in plain
functions so it can be unit tested with a fake `MediaLibrary` if desired.
