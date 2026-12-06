# Store - Type III

This is a Type III module. All code in here is AI written and may be rewritten at will.
Every file must carry the Type III header from the top level README and no other comments.
Do not edit this README or any interface.

## What to implement

`FilePlayerStore` in `ch.vitomaiocchi.navidromeclient.player.store`.
It implements `PlayerStore` from `:player:interfaces`. Read `PlayerStore`, `Persisted`,
`PersistedQueue`, `PersistedPlayback` and the top level types they contain (`Track`, `QueueItem`,
`TrackList`, `SortType`, `SortOrder`) first.

The constructor is fixed and must not change:

```kotlin
class FilePlayerStore(context: Context) : PlayerStore
```

## Libraries

- Android framework: `android.util.AtomicFile` and `org.json` (`JSONObject`, `JSONArray`).
  Do not add a serialization library.
- kotlinx-coroutines (from `:interfaces`).

## Format

Two files in `context.filesDir`:

- `player_queue.json`: the `PersistedQueue`. Large (a few hundred tracks), written on queue changes.
- `player_playback.json`: the `PersistedPlayback`. Tiny, written often (position).

They are separate so that saving the position never re-serializes the queue.

Every file is a JSON object with `"version": 1`. Encode every field explicitly:

- `Track`: all fields, `duration` as milliseconds.
- `QueueItem`: `uid` and the track.
- `TrackList`: an object with `"type"` (`album`, `playlist`, `library`, `empty`) and the fields of the variant,
  enums by `name`.
- `Duration` as milliseconds, nullable values as absent keys.

## Behaviour

- `saveQueue(queue)` / `savePlayback(playback)` never block and never do IO on the caller's thread
  (the player thread). They store the value in an `AtomicReference` (one per file) and signal a
  writer coroutine through a `Channel<Unit>(Channel.CONFLATED)`.
- The writer runs on `Dispatchers.IO` in a `CoroutineScope(SupervisorJob() + Dispatchers.IO)`.
  After a signal it waits 300 ms (to combine bursts), then takes the latest values, serializes them and
  writes each changed file with `AtomicFile.startWrite` / `finishWrite` (`failWrite` on error).
  Serialization happens on the writer, never on the caller. The latest value always wins.
- `load()`: reads both files inside `withContext(Dispatchers.IO)`. A missing file gives `null` for its part.
  A corrupt file or an unknown version gives `null` for its part and the file is deleted. `load` never throws.
  It is called once at startup and must be fast (no more than one read per file).

## Performance

- The constructor runs on the main thread during app start: no IO in the constructor.
- `saveQueue`/`savePlayback` are called from the player thread, sometimes many times per second
  (queue edits while dragging). They must be O(1): store a reference and signal. No copying, no JSON.
- One write per file per burst, never one per call.

## Testing

No unit tests are required: `org.json` and `AtomicFile` do not work in plain JVM unit tests.
