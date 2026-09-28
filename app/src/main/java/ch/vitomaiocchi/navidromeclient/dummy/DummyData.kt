package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.TrackListItem
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** A fixed fake library: the same values on every run, so the ui can be built against it. */
object DummyData {
    val artists: List<Artist> = (1..8).map { i ->
        Artist(id = "artist$i", name = "Artist $i", coverArt = "artist$i")
    }

    val albums: List<Album> = (1..24).map { i ->
        val artist = artists[(i - 1) % artists.size]
        Album(
            id = "album$i",
            name = "Album $i",
            artist = artist.name,
            coverArt = "album$i",
            artistId = artist.id,
            userRating = i % 6,
        )
    }

    val tracks: List<Track> = (1..120).map { i ->
        val album = albums[(i - 1) % albums.size]
        Track(
            id = "track$i",
            title = "Track $i",
            artist = album.artist,
            coverArt = album.coverArt,
            artistId = album.artistId,
            albumId = album.id,
            userRating = i % 6,
            duration = (2 + i % 4).minutes + (i % 60).seconds,
        )
    }

    // Not "Liked Songs": the ui shows that one itself, from the Starred tracklist.
    private val playlistNames =
        listOf("Recently Added", "Most Played", "Top Rated", "Starred", "Discover", "Offline")

    val playlists: List<Playlist> = playlistNames.mapIndexed { i, name ->
        val id = "playlist${i + 1}"
        val songs = playlistTracks(id)
        Playlist(
            id = id,
            name = name,
            coverArt = id,
            songCount = songs.size,
            duration = songs.fold(Duration.ZERO) { acc, track -> acc + track.duration },
        )
    }

    /** Every nth track, so each playlist has a different fixed size. */
    fun playlistTracks(playlistId: String): List<Track> {
        val n = playlistId.removePrefix("playlist").toIntOrNull() ?: 1
        return tracks.filterIndexed { i, _ -> i % (n + 1) == 0 }
    }

    fun tracksFor(trackList: TrackList): List<Track> = when (trackList) {
        TrackList.Empty -> emptyList()
        is TrackList.Album -> tracks.filter { it.albumId == trackList.albumId }
        is TrackList.Playlist -> playlistTracks(trackList.playlistId)
        // "Liked songs" is the library sorted by starred date, so it lists the rated tracks.
        is TrackList.Library ->
            if (trackList.sortType == SortType.STARRED_DATE) tracks.filter { it.userRating >= 4 }
            else tracks
    }
}

internal class DummyTrackListItem(private val track: Track) : TrackListItem {
    override suspend fun fetch(): Flow<Track?> = flowOf(track)
}
