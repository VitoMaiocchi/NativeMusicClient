# Navidrome Music Client

This is a native Android port of my discontinued Flutter SubsonicClient.

### Compile and Run

Create the file `credentials.env`:

```
SUBSONIC_URL=https://example.com
SUBSONIC_USER=username
SUBSONIC_PASSWORD=password
```

The flags `DUMMY_LIBRARY` and `DUMMY_PLAYER` can also be set in `credentials.env`.
They currently do nothing. They are meant to replace the library and the player
by a fast local fake, which makes it easy to tell whether a problem comes from
the UI, the library or the player.

## Architecture

### File and Module Types

- **Type I:** Human only (no LLMs, Autonomous Agents, etc.)
- **Type II:** Hybrid (both Humans and minor edits by Agents)
- **Type III:** Slop Code (fully AI slop and may be deleted or rewritten with no consideration)

### Module Structure

To keep the code readable for humans and the context window small for agents
a strict module hierarchy and dependence is enforced at compile time.
In general the structure consists of Type I interfaces. These interfaces contain
precise comments and details on the expected behavior of the interface implementation.
Each interface is implemented by one Type III module. Each Type III module only has
access to the interface module, i.e. a Type III module may only depend on Type I code.
This ensures that the context window for any autonomous agent stays manageable, and
its output testable.

Modules with submodules follow the same pattern: the module itself only contains the
glue code that builds the submodules and hands the result to the app.
One submodule implements the top level interface using only the submodule interfaces.

Every Type III submodule has a `README.md` that specifies what it implements, how,
which libraries to use and what it must do to perform well. The README is part of the
specification and may only be edited by humans.

#### App - Type II

Glue code only. The Application creates the Media Library and the Player once at startup
and the Activity hands them to the UI. The app never sees any submodule.

Dependencies: Interfaces, Media Library, Player, User Interface

##### Interfaces - Type I

Contains all the top level interfaces that define the fundamental functions of the app.

Dependencies: None

##### Media Library - Type II

Glue code that builds the Media Library out of its submodules. The Media Library provides
metadata, cover art and audio sources both offline and online. The library is never
synced as a whole. Whatever is shown is revalidated with the server.

Dependencies: Interfaces + all Media Library submodules

Note: All submodules also inherit the dependence on the top level interfaces.

- Interfaces - Type I

  Provides the interfaces between the various Media Library submodules.

  Dependencies: None
- Library - Type III

  Implements the Media Library. Handles paging, memory caching, revalidation
  and decides which tracks are kept offline.

  Dependencies: Interfaces
- Database - Type III

  Persistent cache of what was fetched from the server. Lists are stored in server order.

  Dependencies: Interfaces
- Media Sources - Type III

  Cover art (fetch, decode, memory and disk cache) and the offline audio cache.
  It knows nothing about lists, it only downloads the tracks it is given.

  Dependencies: Interfaces
- Network - Type III

  Implements the Subsonic API as well as the unstable native Navidrome API.
  All network calls (except for simple media fetch with included credentials)
  happen in here. Therefore, one could easily make the app work for a different backend.
  Also reports if the server is reachable.

  Dependencies: Interfaces

##### Player - Type II

Glue code that builds the Player out of its submodules. The Player plays audio, creates
the Android player notification and keeps a persistent queue.

Dependencies: Interfaces + all Player submodules

Note: All submodules also inherit the dependence on the top level interfaces.

- Interfaces - Type I

  Provides the interfaces between the various Player submodules.

  Dependencies: None
- Playback - Type III

  Implements the Player. Contains ExoPlayer, the MediaSession, the notification,
  the foreground service and scrobbling. Everything runs on one player thread.

  Dependencies: Interfaces
- Queue - Type III

  Pure queue state. The active queue (user queue) and a window of the passive queue
  (the rest of the tracklist). No IO.

  Dependencies: Interfaces
- Store - Type III

  Persists the queue and the playback position between app launches.

  Dependencies: Interfaces

##### User Interface - Type II

This module's purpose is obvious. It uses the top level interfaces to implement the actual app UI.

Dependencies: Interfaces


### File Comments

Here are some rules to guarantee that most text in the repo is
short and made by and for humans.

Each code file must include one of these headers:

```
Type I File
No AI or autonomous agent may modify or delete this file in any way.
It should only be edited by humans and kept minimal and readable.
```

```
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
```

```
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
[here a 1-3 sentence description of what the file does]
```

Furthermore, AI coding agents must always follow these comment rules:

- Type III files should not contain a single comment except the header.
- AI agents may not create or edit text files of any kind (README, txt, etc.).
- When editing Type II files AI/agents should avoid writing comments at all costs.
  If a comment is necessary then the code is not clean enough.
