/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
In-memory fake artists, albums, tracks and playlists with cached sorting and filtering.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

internal class DummyCatalog(
    private val albumCount: Int = 400,
    private val tracksPerAlbum: Int = 10,
    private val artistCount: Int = 40,
) {
    val artists: List<Artist>
    val albums: List<Album>
    val playlists: List<Playlist>

    private val albumById = HashMap<String, Album>()
    private val artistById = HashMap<String, Artist>()
    private val playlistById = HashMap<String, Playlist>()
    private val trackById = HashMap<String, Track>()
    private val albumTracks = HashMap<String, List<Track>>()
    private val artistAlbums = HashMap<String, List<Album>>()
    private val playlistTracks = HashMap<String, List<Track>>()
    private val allTracks: List<Track>

    private val cache = ConcurrentHashMap<Any, List<*>>()

    init {
        val builtArtists = ArrayList<Artist>(artistCount)
        for (a in 0 until artistCount) {
            builtArtists += Artist(
                id = "artist-$a",
                coverArt = "artist-$a",
                name = "${ArtistNames[a % ArtistNames.size]}${suffix(a)}",
            )
        }
        artists = builtArtists
        builtArtists.forEach { artistById[it.id] = it }

        val builtAlbums = ArrayList<Album>(albumCount)
        val builtTracks = ArrayList<Track>(albumCount * tracksPerAlbum)
        for (i in 0 until albumCount) {
            val artist = builtArtists[i % builtArtists.size]
            val album = Album(
                id = "album-$i",
                coverArt = "album-$i",
                name = "${AlbumNames[i % AlbumNames.size]}${suffix(i)}",
                artist = artist.name,
                artistId = artist.id,
                userRating = (i * 5) % 6,
            )
            builtAlbums += album
            albumById[album.id] = album
            val tracks = ArrayList<Track>(tracksPerAlbum)
            for (t in 0 until tracksPerAlbum) {
                val track = Track(
                    id = "track-$i-$t",
                    coverArt = album.coverArt,
                    title = "${TrackNames[t % TrackNames.size]}${suffix(i * tracksPerAlbum + t)}",
                    artist = artist.name,
                    artistId = artist.id,
                    albumId = album.id,
                    userRating = (i + t) % 6,
                    duration = (95 + ((i * 37 + t * 53) % 190)).seconds,
                    offline = false,
                )
                tracks += track
                trackById[track.id] = track
                builtTracks += track
            }
            albumTracks[album.id] = tracks
            artistAlbums[artist.id] = artistAlbums[artist.id].orEmpty() + album
        }
        albums = builtAlbums
        allTracks = builtTracks

        val builtPlaylists = ArrayList<Playlist>(PlaylistCount)
        for (p in 0 until PlaylistCount) {
            val tracks = ArrayList<Track>()
            for (n in 0 until 12) tracks += builtTracks[(p * 31 + n * 7) % builtTracks.size]
            val playlist = Playlist(
                id = "playlist-$p",
                coverArt = "playlist-$p",
                name = "${PlaylistNames[p % PlaylistNames.size]}${suffix(p)}",
                songCount = tracks.size,
                duration = tracks.fold(0.seconds) { acc, track -> acc + track.duration },
            )
            builtPlaylists += playlist
            playlistById[playlist.id] = playlist
            playlistTracks[playlist.id] = tracks
        }
        playlists = builtPlaylists
    }

    fun tracksOf(list: TrackList): List<Track> =
        when (list) {
            is TrackList.Album ->
                albumTracks[list.albumId].orEmpty()
            is TrackList.Playlist ->
                playlistTracks[list.playlistId].orEmpty()
            is TrackList.Library ->
                sortTracks(allTracks, list.sortType, list.sortOrder, list.query)
            TrackList.Empty -> emptyList()
        }

    fun albumsOf(list: AlbumList): List<Album> =
        when (list) {
            is AlbumList.Artist ->
                artistAlbums[list.artistId].orEmpty()
            is AlbumList.Library ->
                sortAlbums(albums, list.sortType, list.sortOrder, list.query)
        }

    fun artistsOf(list: ArtistList): List<Artist> =
        when (list) {
            is ArtistList.Library ->
                sortArtists(artists, list.sortType, list.sortOrder, list.query)
        }

    fun album(id: String): Album? = albumById[id]

    fun artist(id: String): Artist? = artistById[id]

    fun playlist(id: String): Playlist? = playlistById[id]

    fun track(id: String): Track? = trackById[id]

    fun item(id: String): MediaItem? =
        albumById[id] ?: artistById[id] ?: playlistById[id] ?: trackById[id]

    private fun sortTracks(source: List<Track>, type: SortType, order: SortOrder, query: String): List<Track> =
        cached(Triple("tracks", type, order) to query) {
            val filtered = if (query.isBlank()) source else source.filter {
                it.title.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true)
            }
            val sorted = when (type) {
                SortType.TOP_RATED -> filtered.sortedBy { it.userRating }
                SortType.RECENTLY_ADDED -> filtered.sortedBy { it.id }
                SortType.RECENTLY_LISTENED -> filtered.sortedBy { it.duration }
                SortType.STARRED_DATE -> filtered.sortedBy { it.title }
                SortType.MOST_PLAYED -> filtered.sortedBy { it.albumId }
            }
            if (order == SortOrder.ASCENDING) sorted else sorted.asReversed()
        }

    private fun sortAlbums(source: List<Album>, type: SortType, order: SortOrder, query: String): List<Album> =
        cached(Triple("albums", type, order) to query) {
            val filtered = if (query.isBlank()) source else source.filter {
                it.name.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true)
            }
            val sorted = when (type) {
                SortType.TOP_RATED -> filtered.sortedBy { it.userRating }
                SortType.RECENTLY_ADDED -> filtered.sortedBy { it.id }
                SortType.RECENTLY_LISTENED -> filtered.sortedBy { it.artist }
                SortType.STARRED_DATE -> filtered.sortedBy { it.name }
                SortType.MOST_PLAYED -> filtered.sortedBy { it.id }
            }
            if (order == SortOrder.ASCENDING) sorted else sorted.asReversed()
        }

    private fun sortArtists(source: List<Artist>, type: SortType, order: SortOrder, query: String): List<Artist> =
        cached(Triple("artists", type, order) to query) {
            val filtered = if (query.isBlank()) source else source.filter { it.name.contains(query, ignoreCase = true) }
            val sorted = filtered.sortedBy { it.name }
            if (order == SortOrder.ASCENDING) sorted else sorted.asReversed()
        }

    @Suppress("UNCHECKED_CAST")
    private fun <T> cached(key: Any, build: () -> List<T>): List<T> {
        cache[key]?.let { return it as List<T> }
        val value = build()
        if (cache.size >= CacheEntries) cache.clear()
        cache[key] = value
        return value
    }

    private fun suffix(index: Int): String = " ${index + 1}"

    private companion object {
        const val PlaylistCount = 8

        const val CacheEntries = 32

        val ArtistNames = listOf(
            "Neon Vesper", "Paper Lantern", "Copper Sky", "Moonlit Static", "Velvet Transit",
            "Glass Harbor", "Slow Comet", "Iron Meadow", "Little Machines", "Amber Signal",
            "Quiet Riot Act", "Northern Tides",
        )

        val AlbumNames = listOf(
            "Midnight Render", "Soft Errors", "Analog Dreams", "Blue Hour", "Signal Lost",
            "Chrome Garden", "Low Orbit", "Static Bloom", "Ghost Frequency", "Late Ferry",
            "Night Bus", "Warm Noise", "Empty Rooms", "Paper Moon", "After Glow",
            "Second Take", "Slow Motion", "Outer Ring", "Faded Lines", "Tape Loops",
            "Hollow Sun", "Grey Coast", "Neon Rain", "Bright Static",
        )

        val TrackNames = listOf(
            "Intro", "Undertow", "Half Light", "Carousel", "Slow Burn", "Neon Dust",
            "Field Notes", "Interlude", "Afterimage", "Low Tide", "Static", "Reprise",
            "Long Way Down", "Window Seat", "Paper Cut", "Cold Start",
        )

        val PlaylistNames = listOf(
            "Night Drive", "Focus", "Slow Morning", "Rainy Window", "Loud & Fast",
            "Sunday Static", "Deep Cuts", "Commute",
        )
    }
}
