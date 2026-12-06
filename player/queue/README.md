# Queue - Type III

This is a Type III module. All code in here is AI written and may be rewritten at will.
Every file must carry the Type III header from the top level README and no other comments.
Do not edit this README or any interface.

## What to implement

`WindowPlayerQueue` in `ch.vitomaiocchi.navidromeclient.player.queue`.
It implements `PlayerQueue` from `:player:interfaces`. Read `PlayerQueue`, `PersistedQueue`,
the top level `Player` (its requirements comment describes the queue) and `Queue`/`QueueItem` first.

The constructor is fixed and must not change:

```kotlin
class WindowPlayerQueue() : PlayerQueue
```

## Libraries

Pure Kotlin stdlib. No coroutines, no flows, no Android classes, no IO, no locks.
Tests: JUnit 4 is available in `src/test`.

## Model

Spotify style queue:

- `current`: the playing item, or `null`.
- `active`: the user queue. `add` appends here. It is played before `passive` and survives `play`.
- `passive`: a frozen window of the next tracks of the context (the tracklist that was played).
  It is replaced by `play`. It never changes when the library changes, only through the calls below.
- `history`: the last played items, at most 50 (drop the oldest). Only used by `previous`. Not part of `Queue`.
- `context`, `contextNext` (index in the context where the next page starts),
  `contextAnchor` (id of the track at `contextNext - 1`), `passiveHasMore`.
- `nextUid: Long`, starts at 1. Every new `QueueItem` gets `nextUid++`. A uid is never reused,
  also not after `restore` (continue from `saved.nextUid`).

Internally keep `active`, `passive` as `ArrayList` and `history` as `ArrayDeque`. Store for every item
whether it came from active or passive (needed by `previous`).

## Operations

Unknown uids are ignored (no exception, no change). The current item can not be moved or removed.

- `queue`: an immutable `Queue` snapshot (`active.toList()` etc.). Cache it and rebuild it only after a
  mutation, so reading it twice without a change returns the same instance. The player publishes it in
  a `StateFlow`; returning the same instance avoids a useless emission.
- `play(context, startIndex, start, upcoming, hasMore)`:
  move `current` into history (if any), `current = new item(start)`, `passive = new items(upcoming)`,
  `active` unchanged, `context = context`, `contextNext = startIndex + 1 + upcoming.size`,
  `contextAnchor = (upcoming.lastOrNull() ?: start).id`, `passiveHasMore = hasMore`.
- `add(track)`: append a new item to `active`. If `current` is `null` the item becomes current instead.
- `move(uid, active, after)`: look up the item in `active` or `passive` and, before changing anything,
  the target position: `after == null` is index 0 of the target list, otherwise right after the item `after`
  in the target list. If either lookup fails, do nothing. Then remove the item and insert it at the target.
  Moving between active and passive is allowed.
- `remove(uid)`: remove the item from `active` or `passive`.
- `skipTo(uid)`: move `current` into history.
  - uid in `active` at index i: drop `active[0 until i]`, the item becomes current.
  - uid in `passive` at index i: drop `passive[0 until i]`, the item becomes current, `active` is kept.
  - Returns `false` and changes nothing if the uid is unknown.
- `advance(isPlayable)`: find the first item in `active`, then in `passive`, for which
  `isPlayable(item.track)` is true. Remove only that item, move `current` into history and make it current.
  Unplayable items that were passed stay where they are (they are played when they become playable again,
  e.g. when the connection returns). Returns `false` and changes nothing if no item is playable.
- `previous()`: if history is empty return `false`. Otherwise put `current` back at the front of the list it
  came from (active or passive) and make the last history item current. Restarting the current track
  instead (position > 3 seconds) is the player's decision, not the queue's.
- `appendContext(tracks, hasMore)`: append new items to `passive`, `contextNext += tracks.size`,
  `contextAnchor = tracks.lastOrNull()?.id ?: contextAnchor`, `passiveHasMore = hasMore`.
- `upcoming(count, isPlayable)`: the first `count` items of `active` then `passive` that are playable,
  in play order. This is exactly the order `advance` would pick them in. Allocate one list of at most `count`.
- `save()`: a `PersistedQueue` with copies of all fields, history included (oldest first).
- `restore(saved)`: replace the whole state. Items from history are treated as coming from passive.

`previous` after `play` goes back into the history of the old context: that is intended.

## Performance

The queue is called on the player thread on every track change and every queue edit.

- Every operation is O(size of active + passive), never O(context). The context is never materialized here.
- No copies except in `queue` (only after mutation), `upcoming` and `save`.
- Find items by a linear scan over the window lists (a few hundred items at most). Do not maintain extra
  index maps; they cost more than they save at this size.

## Testing

This module is pure logic and must be fully unit tested with JUnit: every operation above including the
ignore cases, `advance` leaving unplayable items in place, `upcoming` matching the order of repeated
`advance` calls, `previous` restoring items to the right list, uid uniqueness after `restore`, and that
`queue` returns the same instance when nothing changed.
