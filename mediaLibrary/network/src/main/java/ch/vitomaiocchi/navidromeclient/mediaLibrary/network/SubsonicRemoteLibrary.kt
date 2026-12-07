/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
RemoteLibrary implementation for the Subsonic API and the native Navidrome API, including connectivity monitoring.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Starred
import java.io.IOException
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration

class SubsonicRemoteLibrary(
    context: Context,
    baseUrl: String,
    username: String,
    password: String,
) : RemoteLibrary {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val salt: String by lazy {
        preferences.getString(SALT_KEY, null) ?: generateSalt().also {
            preferences.edit().putString(SALT_KEY, it).apply()
        }
    }
    private val subsonic = SubsonicApi(baseUrl, username, password) { salt }
    private val navidrome = NavidromeApi(baseUrl, username, password)
    private val monitor = ConnectionMonitor(appContext) {
        withTimeout(3_000) { subsonic.ping() }
    }
    private val starredMutex = Mutex()

    @Volatile
    private var starredCache: Pair<Long, SubsonicStarredDto>? = null

    override val connection: StateFlow<Connection> = monitor.state

    init {
        scope.launch { salt }
    }

    override suspend fun tracksPage(
        list: TrackList.Library,
        offset: Int,
        size: Int,
    ): Page<LibTrack> = online {
        if (list.sortType == SortType.STARRED_DATE) {
            val snapshot = starredSnapshot(allowRefresh = offset == 0)
            starredPage(
                all = snapshot.song.map { it.toLibTrack() },
                order = list.sortOrder,
                query = list.query,
                matches = { track, needle ->
                    track.title.contains(needle, ignoreCase = true) ||
                        track.artist.contains(needle, ignoreCase = true)
                },
                starredAt = { it.starredAt },
                id = { it.id },
                offset = offset,
                size = size,
            )
        } else {
            val page = navidrome.songs(list, offset, size)
            Page(page.items.map { it.toLibTrack() }, page.total)
        }
    }

    override suspend fun albumsPage(
        list: AlbumList.Library,
        offset: Int,
        size: Int,
    ): Page<LibAlbum> = online {
        if (list.sortType == SortType.STARRED_DATE) {
            val snapshot = starredSnapshot(allowRefresh = offset == 0)
            starredPage(
                all = snapshot.album.map { it.toLibAlbum() },
                order = list.sortOrder,
                query = list.query,
                matches = { album, needle ->
                    album.name.contains(needle, ignoreCase = true) ||
                        album.artist.contains(needle, ignoreCase = true)
                },
                starredAt = { it.starredAt },
                id = { it.id },
                offset = offset,
                size = size,
            )
        } else {
            val page = navidrome.albums(list, offset, size)
            Page(page.items.map { it.toLibAlbum() }, page.total)
        }
    }

    override suspend fun artistsPage(
        list: ArtistList.Library,
        offset: Int,
        size: Int,
    ): Page<LibArtist> = online {
        if (list.sortType == SortType.STARRED_DATE) {
            val snapshot = starredSnapshot(allowRefresh = offset == 0)
            starredPage(
                all = snapshot.artist.map { it.toLibArtist() },
                order = list.sortOrder,
                query = list.query,
                matches = { artist, needle -> artist.name.contains(needle, ignoreCase = true) },
                starredAt = { it.starredAt },
                id = { it.id },
                offset = offset,
                size = size,
            )
        } else {
            val page = navidrome.artists(list, offset, size)
            Page(page.items.map { it.toLibArtist() }, page.total)
        }
    }

    override suspend fun playlists(): List<LibPlaylist> = online {
        subsonic.getPlaylists().map { it.toLibPlaylist() }
    }

    override suspend fun track(id: String): LibTrack? = online {
        subsonic.getSong(id)?.toLibTrack()
    }

    override suspend fun album(id: String): AlbumDetail? = online {
        val dto = subsonic.getAlbum(id) ?: return@online null
        AlbumDetail(dto.toLibAlbum(), dto.song.map { it.toLibTrack() })
    }

    override suspend fun artist(id: String): ArtistDetail? = online {
        val dto = subsonic.getArtist(id) ?: return@online null
        ArtistDetail(dto.toLibArtist(), dto.album.map { it.toLibAlbum() })
    }

    override suspend fun playlist(id: String): PlaylistDetail? = online {
        val dto = subsonic.getPlaylist(id) ?: return@online null
        PlaylistDetail(dto.toLibPlaylist(), dto.entry.map { it.toLibTrack() })
    }

    override suspend fun starred(): Starred = online {
        val dto = subsonic.getStarred2()
        starredCache = System.currentTimeMillis() to dto
        Starred(
            tracks = dto.song.map { it.toLibTrack() },
            albums = dto.album.map { it.toLibAlbum() },
            artists = dto.artist.map { it.toLibArtist() },
        )
    }

    override suspend fun setRating(id: String, rating: Int): Unit = online {
        subsonic.setRating(id, rating)
    }

    override suspend fun setStarred(id: String, starred: Boolean): Unit = online {
        subsonic.setStarred(id, starred)
        starredCache = null
    }

    override suspend fun scrobble(id: String, timestamp: Duration): Unit = online {
        subsonic.scrobble(id, timestamp.inWholeMilliseconds)
    }

    override fun coverArtUrl(coverArtId: String, size: Int): String =
        subsonic.coverArtUrl(coverArtId, size)

    override fun streamUrl(trackId: String): String = subsonic.streamUrl(trackId)

    private suspend fun <T> online(block: suspend () -> T): T {
        if (monitor.state.value == Connection.OFFLINE) throw IOException("offline")
        return try {
            block().also { monitor.reportSuccess() }
        } catch (e: IOException) {
            if (e is SubsonicApiException) monitor.reportSuccess() else monitor.reportFailure()
            throw e
        }
    }

    private suspend fun starredSnapshot(allowRefresh: Boolean): SubsonicStarredDto {
        val cached = starredCache
        if (cached != null &&
            (!allowRefresh || System.currentTimeMillis() - cached.first < STARRED_TTL_MS)
        ) {
            return cached.second
        }
        return starredMutex.withLock {
            val current = starredCache
            if (current != null &&
                (!allowRefresh || System.currentTimeMillis() - current.first < STARRED_TTL_MS)
            ) {
                return@withLock current.second
            }
            val fresh = subsonic.getStarred2()
            starredCache = System.currentTimeMillis() to fresh
            fresh
        }
    }

    private fun generateSalt(): String {
        val random = SecureRandom()
        return List(SALT_LENGTH) { SALT_ALPHABET[random.nextInt(SALT_ALPHABET.length)] }.joinToString("")
    }

    private companion object {
        const val PREFERENCES = "subsonic_auth"
        const val SALT_KEY = "salt"
        const val SALT_LENGTH = 12
        const val SALT_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        const val STARRED_TTL_MS = 30_000L
    }
}

private fun <T> starredPage(
    all: List<T>,
    order: SortOrder,
    query: String,
    matches: (T, String) -> Boolean,
    starredAt: (T) -> Long?,
    id: (T) -> String,
    offset: Int,
    size: Int,
): Page<T> {
    val needle = query.trim()
    val filtered = if (needle.isEmpty()) all else all.filter { matches(it, needle) }
    val ordered = filtered.sortedWith(
        if (order == SortOrder.ASCENDING) {
            compareBy<T>({ starredAt(it) ?: 0L }, { id(it) })
        } else {
            compareByDescending<T> { starredAt(it) ?: 0L }.thenBy { id(it) }
        },
    )
    return Page(ordered.drop(offset).take(size), ordered.size)
}
