package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.MediaSources
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibAlbum
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibArtist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibPlaylist
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.AlbumDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.ArtistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.LibSearchResult
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.PlaylistDetail
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.SearchPage
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout

// --- Builders. Defaults are deterministic so a row can be compared by value. ---

internal fun libTrack(
    id: String,
    title: String = "Track $id",
    artist: String = "Artist",
    artistId: String = "artist-$id",
    albumId: String = "album-$id",
    coverArt: String = "art-$id",
    userRating: Int = 0,
    duration: Duration = 180.seconds,
    playCount: Long = 0,
    playDate: Long? = null,
    createdAt: Long? = null,
    starredAt: Long? = null,
    trackNumber: Int? = null,
    discNumber: Int? = null,
    year: Int? = null,
    size: Long? = null,
): LibTrack = LibTrack(
    id, title, artist, artistId, albumId, coverArt, userRating, duration,
    playCount, playDate, createdAt, starredAt, trackNumber, discNumber, year, size,
)

internal fun libAlbum(
    id: String,
    name: String = "Album $id",
    artist: String = "Artist",
    artistId: String = "artist",
    coverArt: String = "art-$id",
    userRating: Int = 0,
    playCount: Long = 0,
    playDate: Long? = null,
    createdAt: Long? = null,
    starredAt: Long? = null,
    songCount: Int = 0,
    year: Int? = null,
): LibAlbum = LibAlbum(
    id, name, artist, artistId, coverArt, userRating,
    playCount, playDate, createdAt, starredAt, songCount, year,
)

internal fun libArtist(
    id: String,
    name: String = "Artist $id",
    coverArt: String = "art-$id",
    userRating: Int = 0,
    playCount: Long = 0,
    playDate: Long? = null,
    createdAt: Long? = null,
    starredAt: Long? = null,
    albumCount: Int = 0,
): LibArtist = LibArtist(
    id, name, coverArt, userRating, playCount, playDate, createdAt, starredAt, albumCount,
)

internal fun libPlaylist(
    id: String,
    name: String = "Playlist $id",
    coverArt: String = "art-$id",
    songCount: Int = 0,
    duration: Duration = 12.minutes,
    createdAt: Long? = null,
    updatedAt: Long? = null,
    ownerName: String = "owner",
): LibPlaylist = LibPlaylist(id, name, coverArt, songCount, duration, createdAt, updatedAt, ownerName)

// --- Local seam: an in-memory stand-in for the SQLite cache. It mirrors the real
// ORDER BY / LIMIT OFFSET behaviour and upserts by id, and counts its writes so a
// test can assert that an unchanged answer is not written back. ---

internal class FakeLocalLibrary : LocalLibrary {

    val tracksById = LinkedHashMap<String, LibTrack>()
    val albumsById = LinkedHashMap<String, LibAlbum>()
    val artistsById = LinkedHashMap<String, LibArtist>()
    val playlistsById = LinkedHashMap<String, LibPlaylist>()
    val playlistEntries = LinkedHashMap<String, MutableList<String>>()

    var trackWrites = 0
        private set
    var albumWrites = 0
        private set
    var artistWrites = 0
        private set
    var playlistWrites = 0
        private set
    var playlistContentWrites = 0
        private set

    fun seedTracks(vararg rows: LibTrack) = rows.forEach { tracksById[it.id] = it }
    fun seedAlbums(vararg rows: LibAlbum) = rows.forEach { albumsById[it.id] = it }
    fun seedArtists(vararg rows: LibArtist) = rows.forEach { artistsById[it.id] = it }
    fun seedPlaylists(vararg rows: LibPlaylist) = rows.forEach { playlistsById[it.id] = it }

    fun seedPlaylistContent(playlist: LibPlaylist, tracks: List<LibTrack>) {
        playlistsById[playlist.id] = playlist
        tracks.forEach { tracksById[it.id] = it }
        playlistEntries[playlist.id] = tracks.map { it.id }.toMutableList()
    }

    override suspend fun getTracks(trackList: TrackList, offset: Int, size: Int): List<LibTrack> {
        if (size <= 0 || offset < 0) return emptyList()
        val all = when (trackList) {
            TrackList.Empty -> emptyList()
            is TrackList.Album -> tracksById.values
                .filter { it.albumId == trackList.albumId }
                .sortedWith(compareBy({ it.discNumber ?: 0 }, { it.trackNumber ?: 0 }, { it.id }))
            is TrackList.Playlist -> (playlistEntries[trackList.playlistId] ?: emptyList())
                .mapNotNull { tracksById[it] }
            is TrackList.Library -> sortTracks(tracksById.values.toList(), trackList.sortType, trackList.sortOrder)
        }
        return all.drop(offset).take(size)
    }

    override suspend fun getAlbums(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): List<LibAlbum> {
        if (size <= 0 || offset < 0) return emptyList()
        return sortAlbums(albumsById.values.toList(), sortType, sortOrder).drop(offset).take(size)
    }

    override suspend fun getArtists(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): List<LibArtist> {
        if (size <= 0 || offset < 0) return emptyList()
        return sortArtists(artistsById.values.toList(), sortType, sortOrder).drop(offset).take(size)
    }

    override suspend fun search(query: String, offset: Int, size: Int): List<LibSearchResult> {
        if (size <= 0 || offset < 0) return emptyList()
        val out = ArrayList<LibSearchResult>()
        tracksById.values.filter { it.title.contains(query, true) || it.artist.contains(query, true) }
            .forEach { out += LibSearchResult.TrackResult(it.toApi()) }
        albumsById.values.filter { it.name.contains(query, true) || it.artist.contains(query, true) }
            .forEach { out += LibSearchResult.AlbumResult(it.toApi()) }
        artistsById.values.filter { it.name.contains(query, true) }
            .forEach { out += LibSearchResult.ArtistResult(it.toApi()) }
        playlistsById.values.filter { it.name.contains(query, true) }
            .forEach { out += LibSearchResult.PlaylistResult(it.toApi()) }
        return out.drop(offset).take(size)
    }

    override suspend fun getTracksSize(trackList: TrackList): Int = when (trackList) {
        TrackList.Empty -> 0
        is TrackList.Album -> tracksById.values.count { it.albumId == trackList.albumId }
        is TrackList.Playlist -> playlistEntries[trackList.playlistId]?.size ?: 0
        is TrackList.Library -> tracksById.size
    }

    override suspend fun getAlbumsSize(): Int = albumsById.size
    override suspend fun getArtistsSize(): Int = artistsById.size

    override suspend fun getSearchSize(query: String): Int = search(query, 0, Int.MAX_VALUE).size

    override suspend fun getPlaylists(): List<LibPlaylist> =
        playlistsById.values.sortedBy { it.name.lowercase() }

    override suspend fun artistAlbums(artistId: String): List<LibAlbum> =
        albumsById.values.filter { it.artistId == artistId }
            .sortedWith(compareBy({ it.year ?: 0 }, { it.name.lowercase() }))

    override suspend fun track(id: String): LibTrack? = tracksById[id]
    override suspend fun album(id: String): LibAlbum? = albumsById[id]
    override suspend fun artist(id: String): LibArtist? = artistsById[id]
    override suspend fun playlist(id: String): LibPlaylist? = playlistsById[id]

    override suspend fun updateTracks(tracks: List<LibTrack>) {
        trackWrites++
        tracks.forEach { tracksById[it.id] = it }
    }

    override suspend fun updateAlbums(albums: List<LibAlbum>) {
        albumWrites++
        albums.forEach { albumsById[it.id] = it }
    }

    override suspend fun updateArtists(artists: List<LibArtist>) {
        artistWrites++
        artists.forEach { artistsById[it.id] = it }
    }

    override suspend fun updatePlaylists(playlists: List<LibPlaylist>) {
        playlistWrites++
        playlists.forEach { playlistsById[it.id] = it }
    }

    override suspend fun updatePlaylistContent(playlist: LibPlaylist, tracks: List<LibTrack>) {
        playlistContentWrites++
        playlistsById[playlist.id] = playlist
        tracks.forEach { tracksById[it.id] = it }
        playlistEntries[playlist.id] = tracks.map { it.id }.toMutableList()
    }

    private fun sortTracks(items: List<LibTrack>, type: SortType, order: SortOrder): List<LibTrack> {
        val by = when (type) {
            SortType.RECENTLY_ADDED -> compareBy<LibTrack> { it.createdAt ?: 0 }
            SortType.RECENTLY_LISTENED -> compareBy { it.playDate ?: 0 }
            SortType.TOP_RATED -> compareBy { it.userRating }
            SortType.STARRED_DATE -> compareBy { it.starredAt ?: 0 }
            SortType.MOST_PLAYED -> compareBy { it.playCount }
        }.thenBy { it.id }
        return if (order == SortOrder.ASCENDING) items.sortedWith(by) else items.sortedWith(by.reversed())
    }

    private fun sortAlbums(items: List<LibAlbum>, type: SortType, order: SortOrder): List<LibAlbum> {
        val by = when (type) {
            SortType.RECENTLY_ADDED -> compareBy<LibAlbum> { it.createdAt ?: 0 }
            SortType.RECENTLY_LISTENED -> compareBy { it.playDate ?: 0 }
            SortType.TOP_RATED -> compareBy { it.userRating }
            SortType.STARRED_DATE -> compareBy { it.starredAt ?: 0 }
            SortType.MOST_PLAYED -> compareBy { it.playCount }
        }.thenBy { it.id }
        return if (order == SortOrder.ASCENDING) items.sortedWith(by) else items.sortedWith(by.reversed())
    }

    private fun sortArtists(items: List<LibArtist>, type: SortType, order: SortOrder): List<LibArtist> {
        val by = when (type) {
            SortType.RECENTLY_ADDED -> compareBy<LibArtist> { it.createdAt ?: 0 }
            SortType.RECENTLY_LISTENED -> compareBy { it.playDate ?: 0 }
            SortType.TOP_RATED -> compareBy { it.userRating }
            SortType.STARRED_DATE -> compareBy { it.starredAt ?: 0 }
            SortType.MOST_PLAYED -> compareBy { it.playCount }
        }.thenBy { it.id }
        return if (order == SortOrder.ASCENDING) items.sortedWith(by) else items.sortedWith(by.reversed())
    }
}

// --- Remote seam: mirrors the real wire layer, and can be taken offline or made
// slow. It records calls so a test can assert what was asked and how often. ---

internal class FakeRemoteLibrary : RemoteLibrary {

    var online = true
    var delayMillis: Long = 0

    val tracks = mutableListOf<LibTrack>()
    val albumsById = LinkedHashMap<String, LibAlbum>()
    val artistsById = LinkedHashMap<String, LibArtist>()
    val playlistsById = LinkedHashMap<String, LibPlaylist>()
    val albumDetails = LinkedHashMap<String, AlbumDetail>()
    val artistDetails = LinkedHashMap<String, ArtistDetail>()
    val playlistDetails = LinkedHashMap<String, PlaylistDetail>()

    /** Overrides the default contains-match used by [search]. */
    var searchProvider: ((String, Int, Int) -> SearchPage)? = null

    var trackPageCalls = 0
        private set
    var albumPageCalls = 0
        private set
    var artistPageCalls = 0
        private set
    var albumDetailCalls = 0
        private set
    var artistDetailCalls = 0
        private set
    var playlistDetailCalls = 0
        private set
    var playlistsCalls = 0
        private set
    var searchCalls = 0
        private set
    val ratingCalls = ArrayList<Pair<String, Int>>()
    val starredCalls = ArrayList<Pair<String, Boolean>>()
    val scrobbles = ArrayList<Pair<String, Long>>()

    /** Makes every write throw, the way a refused or offline server would. */
    var writeFails = false

    fun seedTrackLists(vararg rows: LibTrack) = tracks.addAll(rows)

    fun seedPlaylists(vararg rows: LibPlaylist) = rows.forEach { playlistsById[it.id] = it }

    fun seedAlbumDetail(detail: AlbumDetail) {
        albumsById[detail.album.id] = detail.album
        detail.tracks.forEach { tracks.add(it) }
        albumDetails[detail.album.id] = detail
    }

    fun seedArtistDetail(detail: ArtistDetail) {
        artistsById[detail.artist.id] = detail.artist
        detail.albums.forEach { albumsById[it.id] = it }
        artistDetails[detail.artist.id] = detail
    }

    fun seedPlaylistDetail(detail: PlaylistDetail) {
        playlistsById[detail.playlist.id] = detail.playlist
        detail.tracks.forEach { tracks.add(it) }
        playlistDetails[detail.playlist.id] = detail
    }

    private suspend fun gate() {
        if (delayMillis > 0) delay(delayMillis)
        if (!online) throw IOException("offline")
    }

    override suspend fun tracksPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<LibTrack> {
        trackPageCalls++
        gate()
        val sorted = FakesSort.sortTracks(tracks.toList(), sortType, sortOrder)
        return Page(sorted.drop(offset).take(size), sorted.size)
    }

    override suspend fun albumsPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<LibAlbum> {
        albumPageCalls++
        gate()
        val sorted = FakesSort.sortAlbums(albumsById.values.toList(), sortType, sortOrder)
        return Page(sorted.drop(offset).take(size), sorted.size)
    }

    override suspend fun artistsPage(sortType: SortType, sortOrder: SortOrder, offset: Int, size: Int): Page<LibArtist> {
        artistPageCalls++
        gate()
        val sorted = FakesSort.sortArtists(artistsById.values.toList(), sortType, sortOrder)
        return Page(sorted.drop(offset).take(size), sorted.size)
    }

    override suspend fun playlists(): List<LibPlaylist> {
        playlistsCalls++
        gate()
        return playlistsById.values.sortedBy { it.name.lowercase() }
    }

    override suspend fun track(id: String): LibTrack? {
        gate()
        return tracks.firstOrNull { it.id == id }
    }

    override suspend fun album(id: String): AlbumDetail {
        albumDetailCalls++
        gate()
        return albumDetails[id] ?: error("no album detail seeded for $id")
    }

    override suspend fun artist(id: String): ArtistDetail {
        artistDetailCalls++
        gate()
        return artistDetails[id] ?: error("no artist detail seeded for $id")
    }

    override suspend fun playlist(id: String): PlaylistDetail {
        playlistDetailCalls++
        gate()
        return playlistDetails[id] ?: error("no playlist detail seeded for $id")
    }

    override suspend fun search(query: String, offset: Int, size: Int): SearchPage {
        searchCalls++
        gate()
        searchProvider?.let { return it(query, offset, size) }
        return SearchPage(
            tracks = tracks.filter { it.title.contains(query, true) || it.artist.contains(query, true) }
                .drop(offset).take(size),
            albums = albumsById.values.filter { it.name.contains(query, true) || it.artist.contains(query, true) }
                .drop(offset).take(size),
            artists = artistsById.values.filter { it.name.contains(query, true) }.drop(offset).take(size),
        )
    }

    override suspend fun setRating(id: String, rating: Int) {
        gate()
        if (writeFails) throw IOException("rating refused")
        ratingCalls += id to rating
    }

    override suspend fun setStarred(id: String, starred: Boolean) {
        gate()
        if (writeFails) throw IOException("star refused")
        starredCalls += id to starred
    }

    override suspend fun scrobble(id: String, timestampMillis: Long) {
        gate()
        if (writeFails) throw IOException("scrobble refused")
        scrobbles += id to timestampMillis
    }

    override suspend fun ping() {
        gate()
    }

    override fun coverArtUrl(coverArtId: String, size: Int): String = "cover://$coverArtId/$size"

    override fun streamUrl(trackId: String): String = "stream://$trackId"
}

/** Sorting shared by the two fakes so both agree on the order of a request. */
internal object FakesSort {
    fun sortTracks(items: List<LibTrack>, type: SortType, order: SortOrder): List<LibTrack> {
        val by = when (type) {
            SortType.RECENTLY_ADDED -> compareBy<LibTrack> { it.createdAt ?: 0 }
            SortType.RECENTLY_LISTENED -> compareBy { it.playDate ?: 0 }
            SortType.TOP_RATED -> compareBy { it.userRating }
            SortType.STARRED_DATE -> compareBy { it.starredAt ?: 0 }
            SortType.MOST_PLAYED -> compareBy { it.playCount }
        }.thenBy { it.id }
        return if (order == SortOrder.ASCENDING) items.sortedWith(by) else items.sortedWith(by.reversed())
    }

    fun sortAlbums(items: List<LibAlbum>, type: SortType, order: SortOrder): List<LibAlbum> {
        val by = when (type) {
            SortType.RECENTLY_ADDED -> compareBy<LibAlbum> { it.createdAt ?: 0 }
            SortType.RECENTLY_LISTENED -> compareBy { it.playDate ?: 0 }
            SortType.TOP_RATED -> compareBy { it.userRating }
            SortType.STARRED_DATE -> compareBy { it.starredAt ?: 0 }
            SortType.MOST_PLAYED -> compareBy { it.playCount }
        }.thenBy { it.id }
        return if (order == SortOrder.ASCENDING) items.sortedWith(by) else items.sortedWith(by.reversed())
    }

    fun sortArtists(items: List<LibArtist>, type: SortType, order: SortOrder): List<LibArtist> {
        val by = when (type) {
            SortType.RECENTLY_ADDED -> compareBy<LibArtist> { it.createdAt ?: 0 }
            SortType.RECENTLY_LISTENED -> compareBy { it.playDate ?: 0 }
            SortType.TOP_RATED -> compareBy { it.userRating }
            SortType.STARRED_DATE -> compareBy { it.starredAt ?: 0 }
            SortType.MOST_PLAYED -> compareBy { it.playCount }
        }.thenBy { it.id }
        return if (order == SortOrder.ASCENDING) items.sortedWith(by) else items.sortedWith(by.reversed())
    }
}

/** Collects [count] emissions, failing the test if the flow does not produce them. */
internal suspend fun <T> Flow<T>.takeAll(
    count: Int,
    timeoutMillis: Long = 10_000,
): List<T> = withTimeout(timeoutMillis) { take(count).toList() }

/** Waits for the first emission matching [predicate]. */
internal suspend fun <T> Flow<T>.firstWhere(
    timeoutMillis: Long = 10_000,
    predicate: (T) -> Boolean,
): T = withTimeout(timeoutMillis) { first(predicate) }

/** Polls [block] until it holds, so a background write can be observed. */
internal suspend fun awaitUntil(
    timeoutMillis: Long = 10_000,
    block: () -> Boolean,
): Unit = withTimeout(timeoutMillis) {
    while (!block()) delay(5)
}

/**
 * The source seam, faked: it records what the library asked for and answers
 * deterministically, so a test can tell that the library forwards rather than
 * computing covers or urls itself.
 */
internal class FakeMediaSources : MediaSources {
    val covers = mutableListOf<String>()
    val audios = mutableListOf<String>()

    private fun cover(id: String, size: Int): Flow<CoverArt> {
        covers += "$id:$size"
        return flowOf(CoverArt.Missing)
    }

    override fun coverArt(track: Track, size: Int): Flow<CoverArt> = cover(track.coverArt, size)
    override fun coverArt(album: Album, size: Int): Flow<CoverArt> = cover(album.coverArt, size)
    override fun coverArt(artist: Artist, size: Int): Flow<CoverArt> = cover(artist.coverArt, size)
    override fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt> = cover(playlist.coverArt, size)

    override fun audioSource(track: Track): AudioSource {
        audios += track.id
        return AudioSource.Network("stream://${track.id}")
    }
}
