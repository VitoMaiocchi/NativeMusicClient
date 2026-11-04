/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The RemoteLibrary implementation. It routes each call to the Subsonic client or to the Navidrome native REST client depending on what the request needs.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.AlbumSort
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.ArtistSort
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.Navidrome
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.RestQuery
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.SongSort
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.SortOrder as NavidromeOrder
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.toAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.toArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome.toTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.Subsonic
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.SubsonicStarredDto
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.toAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.toArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.toPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic.toTrack
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient

class RemoteMediaLibrary(
    baseUrl: String,
    username: String,
    password: String,
    salt: String,
) : RemoteLibrary {

    private val http = OkHttpClient()
    private val subsonic = Subsonic(baseUrl, username, password, salt, http = http)
    private val navidrome = Navidrome(baseUrl, username, password, http)
    private val starredSnapshot = RefreshingValue<StarredSnapshot>(STARRED_SNAPSHOT_TTL_MS)

    override suspend fun tracksPage(
        sortType: SortType,
        sortOrder: SortOrder,
        query: String,
        offset: Int,
        size: Int,
    ): Page<LibTrack> {
        if (sortType == SortType.STARRED_DATE) {
            val starred = starredSnapshot.get(refresh = offset == 0) { StarredSnapshot(subsonic.getStarred2()) }
                .tracks(sortOrder)
            return starredPage(
                starred, sortOrder, query,
                { track, needle -> track.title.contains(needle, true) || track.artist.contains(needle, true) },
                LibTrack::starredAt,
                LibTrack::id,
                offset, size,
                preSorted = true,
            )
        }
        val page = navidrome.getSongs(songQuery(sortType, sortOrder, query, offset, size))
        return Page(page.items.map { it.toTrack() }, page.total)
    }

    override suspend fun albumsPage(
        sortType: SortType,
        sortOrder: SortOrder,
        query: String,
        offset: Int,
        size: Int,
    ): Page<LibAlbum> {
        if (sortType == SortType.STARRED_DATE) {
            val starred = starredSnapshot.get(refresh = offset == 0) { StarredSnapshot(subsonic.getStarred2()) }
                .albums(sortOrder)
            return starredPage(
                starred, sortOrder, query,
                { album, needle -> album.name.contains(needle, true) || album.artist.contains(needle, true) },
                LibAlbum::starredAt,
                LibAlbum::id,
                offset, size,
                preSorted = true,
            )
        }
        val page = navidrome.getAlbums(
            RestQuery.page(offset, size, sortType.toAlbumSort(), sortOrder.toNavidromeOrder())
                .filter("name" to query.ifBlank { null }),
        )
        return Page(page.items.map { it.toAlbum() }, page.total)
    }

    override suspend fun artistsPage(
        sortType: SortType,
        sortOrder: SortOrder,
        query: String,
        offset: Int,
        size: Int,
    ): Page<LibArtist> {
        if (sortType == SortType.STARRED_DATE) {
            val starred = starredSnapshot.get(refresh = offset == 0) { StarredSnapshot(subsonic.getStarred2()) }
                .artists(sortOrder)
            return starredPage(
                starred, sortOrder, query,
                { artist, needle -> artist.name.contains(needle, true) },
                LibArtist::starredAt,
                LibArtist::id,
                offset, size,
                preSorted = true,
            )
        }
        val page = navidrome.getArtists(
            RestQuery.page(offset, size, sortType.toArtistSort(), sortOrder.toNavidromeOrder())
                .filter("name" to query.ifBlank { null }),
        )
        return Page(page.items.map { it.toArtist() }, page.total)
    }

    override suspend fun track(id: String): LibTrack? = subsonic.getSong(id)?.toTrack()

    override suspend fun album(id: String): AlbumDetail {
        val dto = subsonic.getAlbum(id) ?: throw IOException("album $id not found")
        return AlbumDetail(dto.toAlbum(), dto.songs.map { it.toTrack() })
    }

    override suspend fun artist(id: String): ArtistDetail {
        val dto = subsonic.getArtist(id) ?: throw IOException("artist $id not found")
        return ArtistDetail(dto.toArtist(), dto.albums.map { it.toAlbum() })
    }

    override suspend fun playlists(): List<LibPlaylist> =
        subsonic.getPlaylists().map { it.toPlaylist() }

    override suspend fun playlist(id: String): PlaylistDetail {
        val dto = subsonic.getPlaylist(id) ?: throw IOException("playlist $id not found")
        return PlaylistDetail(dto.toPlaylist(), dto.entries.map { it.toTrack() })
    }

    override suspend fun setRating(id: String, rating: Int) = subsonic.setRating(id, rating)

    override suspend fun ping() = subsonic.ping()

    override suspend fun setStarred(id: String, starred: Boolean) {
        if (starred) subsonic.star(id) else subsonic.unstar(id)
        starredSnapshot.invalidate()
    }

    override suspend fun scrobble(id: String, timestampMillis: Long) =
        subsonic.scrobble(id, timestampMillis)

    override fun coverArtUrl(coverArtId: String, size: Int): String =
        subsonic.getCoverArtUrl(coverArtId, size)

    override fun streamUrl(trackId: String): String = subsonic.getStreamUrl(trackId)
}

internal class RefreshingValue<T : Any>(private val ttlMillis: Long) {

    private val lock = Mutex()

    @Volatile
    private var cached: Pair<Long, T>? = null

    suspend fun get(refresh: Boolean, fetch: suspend () -> T): T {
        if (!refresh) fresh()?.let { return it }
        return lock.withLock {
            if (!refresh) fresh()?.let { return@withLock it }
            fetch().also { cached = now() to it }
        }
    }

    suspend fun invalidate() {
        lock.withLock { cached = null }
    }

    private fun fresh(): T? =
        cached?.let { (at, value) -> value.takeIf { now() - at < ttlMillis } }

    private fun now(): Long = System.nanoTime() / 1_000_000
}

private const val STARRED_SNAPSHOT_TTL_MS = 5 * 60 * 1000L

private class StarredSnapshot(dto: SubsonicStarredDto) {
    private val allTracks = dto.songs.map { it.toTrack() }
    private val allAlbums = dto.albums.map { it.toAlbum() }
    private val allArtists = dto.artists.map { it.toArtist() }

    private val orderedTracks = ConcurrentHashMap<SortOrder, List<LibTrack>>()
    private val orderedAlbums = ConcurrentHashMap<SortOrder, List<LibAlbum>>()
    private val orderedArtists = ConcurrentHashMap<SortOrder, List<LibArtist>>()

    fun tracks(order: SortOrder): List<LibTrack> =
        orderedTracks.getOrPut(order) { allTracks.starredOrder(order, LibTrack::starredAt, LibTrack::id) }

    fun albums(order: SortOrder): List<LibAlbum> =
        orderedAlbums.getOrPut(order) { allAlbums.starredOrder(order, LibAlbum::starredAt, LibAlbum::id) }

    fun artists(order: SortOrder): List<LibArtist> =
        orderedArtists.getOrPut(order) { allArtists.starredOrder(order, LibArtist::starredAt, LibArtist::id) }
}

private fun songQuery(sortType: SortType, sortOrder: SortOrder, query: String, offset: Int, size: Int): RestQuery =
    RestQuery.page(offset, size, sortType.toSongSort(), sortOrder.toNavidromeOrder())
        .filter("title" to query.ifBlank { null })

internal fun <T> starredPage(
    all: List<T>,
    order: SortOrder,
    query: String,
    matches: (T, String) -> Boolean,
    starredAt: (T) -> Long?,
    id: (T) -> String,
    offset: Int,
    size: Int,
    preSorted: Boolean = false,
): Page<T> {
    val needle = query.trim()
    val matching = if (needle.isEmpty()) all else all.filter { matches(it, needle) }
    val ordered = if (preSorted) matching else matching.starredOrder(order, starredAt, id)
    return Page(ordered.drop(offset).take(size), ordered.size)
}

private fun <T> List<T>.starredOrder(
    order: SortOrder,
    starredAt: (T) -> Long?,
    id: (T) -> String,
): List<T> = sortedWith(
    if (order == SortOrder.ASCENDING) {
        compareBy<T>({ starredAt(it) ?: 0L }, { id(it) })
    } else {
        compareByDescending<T> { starredAt(it) ?: 0L }.thenBy { id(it) }
    },
)

private fun SortType.toSongSort(): SongSort = when (this) {
    SortType.RECENTLY_ADDED -> SongSort.RECENTLY_ADDED
    SortType.RECENTLY_LISTENED -> SongSort.PLAY_DATE
    SortType.TOP_RATED -> SongSort.RATING
    SortType.MOST_PLAYED -> SongSort.PLAY_COUNT
    SortType.STARRED_DATE -> SongSort.STARRED
}

private fun SortType.toAlbumSort(): AlbumSort = when (this) {
    SortType.RECENTLY_ADDED -> AlbumSort.RECENTLY_ADDED
    SortType.RECENTLY_LISTENED -> AlbumSort.PLAY_DATE
    SortType.TOP_RATED -> AlbumSort.AVERAGE_RATING
    SortType.MOST_PLAYED -> AlbumSort.PLAY_COUNT
    SortType.STARRED_DATE -> AlbumSort.STARRED
}

private fun SortType.toArtistSort(): ArtistSort = when (this) {
    SortType.RECENTLY_ADDED -> ArtistSort.RECENTLY_ADDED
    SortType.RECENTLY_LISTENED -> ArtistSort.PLAY_DATE
    SortType.TOP_RATED -> ArtistSort.NAME
    SortType.MOST_PLAYED -> ArtistSort.PLAY_COUNT
    SortType.STARRED_DATE -> ArtistSort.STARRED
}

private fun SortOrder.toNavidromeOrder(): NavidromeOrder = when (this) {
    SortOrder.ASCENDING -> NavidromeOrder.ASC
    SortOrder.DESCENDING -> NavidromeOrder.DESC
}
