# Navidrome Music Client

This is a native android port of my discontinued flutter SubsonicClient

### Compile and Run

create file `credentials.env`:

```
SUBSONIC_URL=https://example.com
SUBSONIC_USER=username
SUBSONIC_PASSWORD=password
```

The library and the player can each be replaced by a fast local fake:

```
DUMMY_LIBRARY=true
DUMMY_PLAYER=true
```

`DUMMY_LIBRARY` serves 400 fake albums and 4000 fake tracks with unique
generated covers. `DUMMY_PLAYER` keeps the queue in memory and synthesizes
audio instead of decoding it. Either flag can be enabled on its own, which
makes it easy to tell whether a problem comes from the UI, the library or
the player.

## Architecture

### File and Module Types

- **Type I:** Human only (no LLMs, Autonomous Agents, etc)
- **Type II:** Hybrid (both Humans and minor edits by Agents)
- **Type III:** Slop Code (fully AI slop and may be deleted or rewritten with no consideration)

### Module Structure

To keep the code readable for humans and the context window small for agents
a strict module hierarchy and dependence is enforced at compile time.
In general the structure consists of Type I interfaces. These interfaces contain 
precise comments and details on the expected behavior of the interface implementation.
Each interface is implemented my one Type III module. Each Type III module only has
access to the interface module, ie a Type III module may only depend on Type I code. 
This ensures that the context window for any autonomous agent stays manageable, and 
it's output testable. 

#### App - Type II

Depends on all modules and combines them into a usable app

Dependencies: Interfaces, Media Library, Player, User Interface

##### Interfaces - Type I

Contains all the top level interfaces that define the fundamental functions of the app.

Dependencies: None

##### Media Library - Type II

Provides implementation for Media Library. This includes providing MetaData, Cover Images and 
Audio Sources both offline and online. 

Dependencies: Interfaces + all Media Library submodules

Note: All submodules also inherit the dependence on the top level interfaces.

- Interfaces - Type I
    
  Provides an interface between the various Media Library submodules. 

  Dependencies: None
- Database - Type III
  
  Offline store for music metadata
  
  Dependencies: Interfaces
- Library - Type III
 
  Combines the various submodules to provide a full Media Library implementation
  with caching.
 
  Dependencies: Interfaces

- Media Sources - Type III
 
  Provides Audio Sources and Cover Art online as well as offline.
  
  Dependencies: Interfaces

- Network - Type III
 
  Implements the Subsonic API as well as the unstable native Navidrome API.
  Almost all network calls (except for simple media fetch with included credentials)
  happen in here. Therefore, one could eaily make the app work for a different backend.
 
  Dependencies: Interfaces

##### Player - III

Player handles playing audio, creating the android player notification and a persistent queue.
The module itself contains all of the service logic: the audio engine on ExoPlayer with its
streaming cache, the MediaSession, the foreground service and the player notification, the
playback orchestration and state machine, scrobbling, and the wiring that combines the queue,
the store and the engine into a `Player`.

Dependencies: Interfaces + all Player submodules

Note: All submodules also inherit the dependence on the top level interfaces.

- Interfaces - Type I

  Provides an interface between the various Player submodules.

  Dependencies: None
- Queue - Type III

  Owns the queue: the current track, the history and the edits. A queue is never
  materialised as a list of tracks but kept as slices, where a slice is either a range
  into the library or a single user queued track, so enqueuing an album costs one slice
  instead of one entry per track. Skips unavailable tracks while offline without
  consuming them and debounces its own persistence.

  Dependencies: Interfaces
- Store - Type III

  Persists the queue slices and the playback position between app launches.

  Dependencies: Interfaces

##### User Interface - II

This Modules purpose is obvious. It uses the top level interfaces to implement the actual app UI

Dependencies: Interfaces


### Files Comments

Here are some rules to guarantee that most text in the repo is
short and made by and for humans.

Each Code file must include one of these headers:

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
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.  

This file may not contain any comments except this one.

What this file does:
[here a 1-3 sentence description of what the file does]
```

Furthermore, AI coding agents must always follow these comment rules:

- Type III Files should not contain a single comment except the header.
- All Type III Modules have exactly one place where readable text exists. That
  location is `ai_info.txt`. This file must exist in each root of a Type III module and only in the
  root of Type III modules. The info file need not be human-readable it is only for other agents.
- AI agents may not create or edit text files of any kind except `ai_info.txt`. 
- When editing Type II files AI/agents should avoid writing comments at all costs.
  If a comment is necessary then the code is not clean enough.