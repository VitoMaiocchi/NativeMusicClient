# Network - Type III

This is a Type III module. All code in here is AI written and may be rewritten at will.
Every file must carry the Type III header from the top level README and no other comments.
Do not edit this README or any interface.

## What to implement

`SubsonicRemoteLibrary` in `ch.vitomaiocchi.navidromeclient.mediaLibrary.network`.
It implements `RemoteLibrary` from `:mediaLibrary:interfaces`. Read that interface and
its types (`LibTrack`, `LibAlbum`, `LibArtist`, `LibPlaylist`, `Page`, `Starred`,
`AlbumDetail`, `ArtistDetail`, `PlaylistDetail`) first.

The constructor is fixed and must not change:

```kotlin
class SubsonicRemoteLibrary(context: Context, baseUrl: String, username: String, password: String) : RemoteLibrary
```

All server communication of the whole app happens in this module. Other modules only use
`coverArtUrl` and `streamUrl` to fetch bytes.

## Libraries

Only these are available. Do not add others.

- OkHttp 5 (`okhttp3.*`) for all HTTP.
- kotlinx-serialization-json for parsing (the serialization plugin is applied, use `@Serializable` DTOs).
- kotlinx-coroutines (from `:interfaces`).
- Android framework: `ConnectivityManager`, `SharedPreferences`, `java.security.MessageDigest`, `java.time.Instant`.

## Files

Suggested split (keep each file small):

- `SubsonicRemoteLibrary.kt`: the class, delegates to the two clients below.
- `Http.kt`: the shared `OkHttpClient` and the `Json` instance.
- `SubsonicApi.kt` + `SubsonicDtos.kt`: Subsonic REST calls and DTOs.
- `NavidromeApi.kt` + `NavidromeDtos.kt`: native Navidrome API calls and DTOs.
- `Mappers.kt`: DTO to `Lib*` mapping.
- `ConnectionMonitor.kt`: the `connection` StateFlow.

## Which API for which call

| RemoteLibrary | API |
|---|---|
| `tracksPage`, `albumsPage`, `artistsPage` | native Navidrome (paged, sorted, filtered) |
| list with `SortType.STARRED_DATE` | Subsonic `getStarred2` (see below) |
| `playlists` | Subsonic `getPlaylists` |
| `track` | Subsonic `getSong` |
| `album` | Subsonic `getAlbum` (album + all its songs in one request) |
| `artist` | Subsonic `getArtist` (artist + all its albums in one request) |
| `playlist` | Subsonic `getPlaylist` (playlist + all entries in one request) |
| `starred` | Subsonic `getStarred2` |
| `setRating` | Subsonic `setRating?id=&rating=` |
| `setStarred` | Subsonic `star?id=` / `unstar?id=` |
| `scrobble` | Subsonic `scrobble?id=&time=<epoch millis>&submission=true` |
| `coverArtUrl` | Subsonic `getCoverArt?id=&size=` URL |
| `streamUrl` | Subsonic `stream?id=` URL |

### Subsonic

- `GET {baseUrl}/rest/{method}?u=..&t=..&s=..&v=1.16.1&c=NavidromeClient&f=json&...`
- `t = md5(password + s)` as lowercase hex, `s` a random salt (12 alphanumeric characters).
- Generate the salt once and store it in `SharedPreferences` so the URLs from `coverArtUrl` and
  `streamUrl` are stable across launches. Read it lazily (`by lazy`), never in the constructor.
- The response is `{"subsonic-response": {"status": "ok"|"failed", "error": {"code", "message"}, ...}}`.
  Error code 70 (not found) means the item does not exist: `track/album/artist/playlist` return `null`.
  Any other `failed` status throws.
- Timestamps (`created`, `played`, `starred`) are ISO-8601 strings: parse with `Instant.parse` to epoch millis.
  `duration` is in seconds. `userRating` is 0..5, missing means 0.
- `coverArtUrl` and `streamUrl` must be pure string building. No IO, no suspension, no allocation of clients.

### Native Navidrome

- Login: `POST {baseUrl}/auth/login` with JSON `{"username": .., "password": ..}`. The response contains `token`.
- Every request sends the header `x-nd-authorization: Bearer <token>`. If a response carries a new
  `x-nd-authorization` header, replace the stored token with it.
- On HTTP 401 log in again once and retry the request once. Guard the login with a `Mutex`
  so parallel requests share one login instead of all logging in.
- Lists: `GET {baseUrl}/api/song`, `/api/album`, `/api/artist` with
  `_start=offset&_end=offset+size&_sort=<field>&_order=ASC|DESC`.
  The total count is in the `X-Total-Count` response header. `Page.total` must always be set from it.
- Search: if `list.query` is not blank add a filter: `title=<query>` for songs, `name=<query>` for albums and artists.
- Sort fields:

  | SortType | song | album | artist |
  |---|---|---|---|
  | RECENTLY_ADDED | `createdAt` | `recently_added` | `recently_added` |
  | RECENTLY_LISTENED | `playDate` | `playDate` | `playDate` |
  | TOP_RATED | `rating` | `rating` | `rating` |
  | MOST_PLAYED | `playCount` | `playCount` | `playCount` |

  `SortOrder.ASCENDING` is `ASC`, `DESCENDING` is `DESC`.

### STARRED_DATE lists

Navidrome can not reliably page starred items sorted by star date. For a `*.Library` list
with `SortType.STARRED_DATE`:

- Fetch `getStarred2` once and keep the result in memory for 30 seconds.
  Refetch it when `offset == 0` and the copy is older than that, and after every `setStarred`.
- Filter by `query` (case insensitive `contains` on title/name and artist), sort by `starredAt`
  in the requested order (ties by id), then return the requested page. `total` is the filtered size.
- `starred()` uses the same request but always fetches fresh.

## connection

`connection: StateFlow<Connection>` is created in the constructor and is always valid.

- Register `ConnectivityManager.registerDefaultNetworkCallback`. No network with
  `NET_CAPABILITY_INTERNET` means `OFFLINE`.
- When a network is available, ping the server (Subsonic `ping`, 3 second timeout).
  Success means `ONLINE`, failure `SERVER_UNREACHABLE`.
- While `SERVER_UNREACHABLE` and a network exists, retry the ping with backoff (2s, 5s, 10s, 30s, then every 60s).
- Every request also updates the state: a successful response sets `ONLINE`,
  an `IOException` sets `SERVER_UNREACHABLE` (or `OFFLINE` if there is no network).
- The initial value comes from `connectivityManager.activeNetwork` (cheap, synchronous).
  The first ping is launched in the background.
- When the value is `OFFLINE`, calls fail fast with an `IOException` instead of waiting for a timeout.

## Errors

- `suspend` calls throw (`IOException` or a subclass) if the server can't be reached or answers with an error.
  Never return empty data instead of throwing: the library would cache the empty data as truth.
- `null` is only returned for "does not exist on the server".

## Performance

The library calls this module for every page the user scrolls to. Latency here is directly visible.

- One single `OkHttpClient` for the whole module (an `object` or a lazy top level `val`).
  Never create a client per call. It holds the connection pool and HTTP/2 connections.
  Timeouts: connect 5s, read 15s, call 20s. Keep `retryOnConnectionFailure` enabled.
- Every network call runs inside `withContext(Dispatchers.IO)`. Never block the caller's thread.
- Write one helper `suspend fun Call.await(): Response` using `enqueue` inside
  `suspendCancellableCoroutine` with `invokeOnCancellation { cancel() }`, so a cancelled
  coroutine (user scrolled away) cancels the HTTP call. Parse the body inside `Dispatchers.IO`.
- Parse with one shared `Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }`.
  Decode directly from the body stream (`json.decodeFromStream(body.byteStream())`) instead of `body.string()`.
  Always close the response (`use { }`).
- DTOs only contain the fields that are mapped. Unused fields cost parse time.
- No request caching, no retry loops with long delays, no logging of response bodies.
- The constructor runs on the main thread during app start. It must not do IO:
  no login, no ping, no `SharedPreferences` reads. Only create objects and launch background work.

## Testing

Pure mapping and URL building can be unit tested. Do not write tests that need a real server.

check the state at the following commit 1b108555 for guidance on how the native navidrome and subsonic api work
