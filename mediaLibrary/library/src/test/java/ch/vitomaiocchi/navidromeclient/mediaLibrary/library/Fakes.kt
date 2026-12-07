/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
In-memory fakes of the four media library interfaces for JVM unit tests.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.Connection
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.CoverStore
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LibraryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.OfflineAudio
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Change
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.DownloadProgress
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ListInfo
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Starred
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

internal fun libTrack(
    id: String,
    title: String = id,
    size: Long? = 1_000_000L,
    rating: Int = 0,
    starredAt: Long? = null,
    coverArt: String = "c-$id",
): LibTrack = LibTrack(
    id = id,
    title = title,
    artist = "artist",
    artistId = "artist-1",
    albumId = "album-1",
    coverArt = coverArt,
    userRating = rating,
    duration = Duration.parse("3m"),
    starredAt = starredAt,
    size = size,
)

internal fun album(id: String, name: String = id): LibAlbum = LibAlbum(
    id = id,
    name = name,
    artist = "artist",
    artistId = "artist-1",
    coverArt = "c-$id",
    userRating = 0,
)

internal fun artist(id: String, name: String = id): LibArtist = LibArtist(
    id = id,
    name = name,
    coverArt = "c-$id",
)

internal class FakeCache : LibraryCache {
    val tracksById = LinkedHashMap<String, LibTrack>()
    val albumsById = LinkedHashMap<String, LibAlbum>()
    val artistsById = LinkedHashMap<String, LibArtist>()
    val playlistsById = LinkedHashMap<String, LibPlaylist>()

    private val lists = HashMap<String, MutableList<String>>()
    private val fetchedAt = HashMap<String, Long>()
    val changesFlow = MutableSharedFlow<Change>(extraBufferCapacity = 64)
    override val changes: Flow<Change> = changesFlow

    val starredWrites = ArrayList<Pair<String, Boolean>>()
    val ratingWrites = ArrayList<Pair<String, Int>>()

    fun seedTrack(item: LibTrack): FakeCache = apply { tracksById[item.id] = item }

    fun seedAlbum(item: LibAlbum): FakeCache = apply { albumsById[item.id] = item }

    fun seedArtist(item: LibArtist): FakeCache = apply { artistsById[item.id] = item }

    fun seedList(list: AbstractList<*>, ids: List<String>) {
        lists[key(list)] = ArrayList(ids)
        fetchedAt[key(list)] = System.currentTimeMillis()
    }

    override suspend fun track(id: String): LibTrack? = tracksById[id]

    override suspend fun album(id: String): LibAlbum? = albumsById[id]

    override suspend fun artist(id: String): LibArtist? = artistsById[id]

    override suspend fun playlist(id: String): LibPlaylist? = playlistsById[id]

    override suspend fun tracks(ids: List<String>): List<LibTrack?> = ids.map { tracksById[it] }

    override suspend fun putTracks(tracks: List<LibTrack>) {
        val changed = HashSet<String>()
        for (item in tracks) {
            if (tracksById[item.id] != item) {
                tracksById[item.id] = item
                changed += item.id
            }
        }
        if (changed.isNotEmpty()) changesFlow.emit(Change(changed, emptySet()))
    }

    override suspend fun putAlbums(albums: List<LibAlbum>) {
        val changed = HashSet<String>()
        for (item in albums) {
            if (albumsById[item.id] != item) {
                albumsById[item.id] = item
                changed += item.id
            }
        }
        if (changed.isNotEmpty()) changesFlow.emit(Change(changed, emptySet()))
    }

    override suspend fun putArtists(artists: List<LibArtist>) {
        val changed = HashSet<String>()
        for (item in artists) {
            if (artistsById[item.id] != item) {
                artistsById[item.id] = item
                changed += item.id
            }
        }
        if (changed.isNotEmpty()) changesFlow.emit(Change(changed, emptySet()))
    }

    override suspend fun putPlaylists(playlists: List<LibPlaylist>) {
        val changed = HashSet<String>()
        for (item in playlists) {
            if (playlistsById[item.id] != item) {
                playlistsById[item.id] = item
                changed += item.id
            }
        }
        if (changed.isNotEmpty()) changesFlow.emit(Change(changed, emptySet()))
    }

    override suspend fun listPage(list: AbstractList<*>, offset: Int, size: Int): List<String?> {
        val stored = lists[key(list)] ?: return List(size) { null }
        return (offset until offset + size).map { position ->
            stored.getOrNull(position)?.takeIf { it.isNotEmpty() }
        }
    }

    override suspend fun listInfo(list: AbstractList<*>): ListInfo? {
        val stored = lists[key(list)] ?: return null
        return ListInfo(stored.count { it.isNotEmpty() }, fetchedAt[key(list)] ?: 0L)
    }

    override suspend fun putListPage(
        list: AbstractList<*>,
        offset: Int,
        ids: List<String>,
        total: Int,
    ) {
        val stored = lists.getOrPut(key(list)) { ArrayList() }
        while (stored.size < total) stored.add("")
        while (stored.size > total) stored.removeAt(stored.size - 1)
        ids.forEachIndexed { index, id ->
            val position = offset + index
            if (position in stored.indices) stored[position] = id
        }
        fetchedAt[key(list)] = System.currentTimeMillis()
        changesFlow.emit(Change(emptySet(), setOf(list)))
    }

    override suspend fun clearList(list: AbstractList<*>) {
        lists.remove(key(list))
        fetchedAt.remove(key(list))
        changesFlow.emit(Change(emptySet(), setOf(list)))
    }

    override suspend fun replaceStarred(
        tracks: Set<String>,
        albums: Set<String>,
        artists: Set<String>,
    ) {
        val changed = HashSet<String>()
        for (item in tracksById.values.toList()) {
            val starred = item.id in tracks
            if (starred != (item.starredAt != null)) {
                tracksById[item.id] = item.copy(starredAt = if (starred) 1L else null)
                changed += item.id
            }
        }
        for (item in albumsById.values.toList()) {
            val starred = item.id in albums
            if (starred != (item.starredAt != null)) {
                albumsById[item.id] = item.copy(starredAt = if (starred) 1L else null)
                changed += item.id
            }
        }
        for (item in artistsById.values.toList()) {
            val starred = item.id in artists
            if (starred != (item.starredAt != null)) {
                artistsById[item.id] = item.copy(starredAt = if (starred) 1L else null)
                changed += item.id
            }
        }
        if (changed.isNotEmpty()) changesFlow.emit(Change(changed, emptySet()))
    }

    override suspend fun setRating(id: String, rating: Int) {
        ratingWrites += id to rating
        tracksById[id]?.let { tracksById[id] = it.copy(userRating = rating) }
        albumsById[id]?.let { albumsById[id] = it.copy(userRating = rating) }
        artistsById[id]?.let { artistsById[id] = it.copy(userRating = rating) }
        changesFlow.emit(Change(setOf(id), emptySet()))
    }

    override suspend fun setStarred(id: String, starred: Boolean) {
        starredWrites += id to starred
        val now = if (starred) System.currentTimeMillis() else null
        tracksById[id]?.let { tracksById[id] = it.copy(starredAt = now) }
        albumsById[id]?.let { albumsById[id] = it.copy(starredAt = now) }
        artistsById[id]?.let { artistsById[id] = it.copy(starredAt = now) }
        changesFlow.emit(Change(setOf(id), emptySet()))
    }

    private fun key(list: AbstractList<*>): String = when (list) {
        is TrackList.Album -> "track-album-${list.albumId}"
        is TrackList.Playlist -> "track-playlist-${list.playlistId}"
        is TrackList.Library -> "track-library-${list.sortType}-${list.sortOrder}-${list.query}"
        TrackList.Empty -> "track-empty"
        is AlbumList.Artist -> "album-artist-${list.artistId}"
        is AlbumList.Library -> "album-library-${list.sortType}-${list.sortOrder}-${list.query}"
        is ArtistList.Library -> "artist-library-${list.sortType}-${list.sortOrder}-${list.query}"
        PlaylistList -> "playlists"
    }
}

internal class FakeRemote : RemoteLibrary {
    override val connection = MutableStateFlow(Connection.ONLINE)

    val trackPages = LinkedHashMap<String, Pair<List<LibTrack>, Int>>()
    val albumPages = LinkedHashMap<String, Pair<List<LibAlbum>, Int>>()
    val artistPages = LinkedHashMap<String, Pair<List<LibArtist>, Int>>()
    var playlists: List<LibPlaylist> = emptyList()
    var star = Starred(emptyList(), emptyList(), emptyList())
    var failSetStarred = false
    var failSetRating = false
    var starFetchCount = 0

    override suspend fun tracksPage(list: TrackList.Library, offset: Int, size: Int): Page<LibTrack> =
        page(trackPages[key(list)], offset, size)

    override suspend fun albumsPage(list: AlbumList.Library, offset: Int, size: Int): Page<LibAlbum> =
        page(albumPages[key(list)], offset, size)

    override suspend fun artistsPage(list: ArtistList.Library, offset: Int, size: Int): Page<LibArtist> =
        page(artistPages[key(list)], offset, size)

    override suspend fun playlists(): List<LibPlaylist> = playlists

    override suspend fun track(id: String): LibTrack? =
        trackPages.values.flatMap { it.first }.firstOrNull { it.id == id }

    override suspend fun album(id: String): AlbumDetail? = null

    override suspend fun artist(id: String): ArtistDetail? = null

    override suspend fun playlist(id: String): PlaylistDetail? = null

    override suspend fun starred(): Starred {
        starFetchCount++
        return star
    }

    override suspend fun setRating(id: String, rating: Int) {
        if (failSetRating) throw IllegalStateException("rating failed")
    }

    override suspend fun setStarred(id: String, starred: Boolean) {
        if (failSetStarred) throw IllegalStateException("star failed")
    }

    override suspend fun scrobble(id: String, timestamp: Duration) = Unit

    override fun coverArtUrl(coverArtId: String, size: Int): String = "https://e/$coverArtId/$size"

    override fun streamUrl(trackId: String): String = "https://e/$trackId"

    private fun <T> page(source: Pair<List<T>, Int>?, offset: Int, size: Int): Page<T> {
        if (source == null) return Page(emptyList(), 0)
        val items = source.first.drop(offset).take(size)
        return Page(items, source.second)
    }

    internal fun key(list: TrackList.Library): String =
        "${list.sortType}-${list.sortOrder}-${list.query}"

    internal fun key(list: AlbumList.Library): String =
        "${list.sortType}-${list.sortOrder}-${list.query}"

    internal fun key(list: ArtistList.Library): String =
        "${list.sortType}-${list.sortOrder}-${list.query}"
}

internal class FakeCovers : CoverStore {
    val pinned = ArrayList<Set<String>>()

    override fun coverArt(coverArtId: String, size: Int): Entry<CoverArt> = object : Entry<CoverArt> {
        override fun peek(): CoverArt = CoverArt.Missing
        override fun observe(): Flow<CoverArt?> = flowOf(CoverArt.Missing)
    }

    override fun pin(coverArtIds: Set<String>) {
        pinned += coverArtIds
    }
}

internal class FakeOfflineAudio : OfflineAudio {
    override val offlineTracks = MutableStateFlow<Set<String>>(emptySet())
    override val progress = MutableStateFlow(DownloadProgress(null, 0, 0))

    @Volatile
    var planned: List<String>? = null

    @Volatile
    var plannedMax: Int? = null

    override fun setOfflineSet(trackIds: List<String>, maxMb: Int) {
        offlineTracks.value = trackIds.toSet()
        planned = trackIds
        plannedMax = maxMb
    }

    override suspend fun audioSource(trackId: String): AudioSource =
        AudioSource.Network("https://e/$trackId")
}
