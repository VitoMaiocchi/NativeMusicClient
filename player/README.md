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
