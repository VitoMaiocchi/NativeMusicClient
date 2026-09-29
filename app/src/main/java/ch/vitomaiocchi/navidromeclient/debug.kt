package ch.vitomaiocchi.navidromeclient

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import ch.vitomaiocchi.navidromeclient.mediaLibrary.MediaRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

private const val BASE_URL = BuildConfig.SUBSONIC_URL
private const val USER = BuildConfig.SUBSONIC_USER
private const val PASS = BuildConfig.SUBSONIC_PASSWORD

private const val TIMEOUT_MS = 20_000L

/**
 * End-to-end smoke test for the :mediaLibrary implementation. The repository is
 * constructed here, in :app, the only module allowed to see every other module.
 */
suspend fun runApiSmokeTest(context: Context): String {
    val out = StringBuilder()
    fun log(s: String) { out.append(s).append('\n') }

    val library = MediaRepository(
        context = context,
        credentials = BackendCredentials(BASE_URL, USER, PASS),
    )

    runCatching {
        val playlists = withTimeout(TIMEOUT_MS) { library.getPlaylists().first { it.isNotEmpty() } }
        log("getPlaylists: ${playlists.size}")
        playlists.take(3).forEach { log("  - ${it.name} (${it.songCount})") }
    }.onFailure { log("getPlaylists FAILED: $it") }

    var sample: Track? = null
    runCatching {
        val items = withTimeout(TIMEOUT_MS) {
            library.getTracks(TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING))
                .first { it.size > 0 }
        }
        log("\ngetTracks(Library, recently added): ${items.size} rows")
        repeat(minOf(3, items.size)) { i ->
            val track = withTimeout(TIMEOUT_MS) { items[i].observe().first { it != null } }
            if (sample == null) sample = track
            log("  - ${track?.title} / ${track?.artist}")
        }
    }.onFailure { log("getTracks(library) FAILED: $it") }

    runCatching {
        val id = sample?.id ?: error("no sample track from the library list")
        val track = withTimeout(TIMEOUT_MS) { library.track(id).first { it != null } }
        log("\ntrack($id): ${track?.title} (${track?.duration})")
        log("  cover: ${library.getImageUrl(track?.coverArt ?: "", 300)}")
        log("  stream: ${library.getAudioStreamUrl(id)}")
    }.onFailure { log("track/urls FAILED: $it") }

    runCatching {
        val albumId = sample?.albumId ?: error("no sample album id")
        val items = withTimeout(TIMEOUT_MS) {
            library.getTracks(TrackList.Album(albumId)).first { it.size > 0 }
        }
        log("\ngetTracks(Album $albumId): ${items.size} rows")
    }.onFailure { log("getTracks(album) FAILED: $it") }

    runCatching {
        val artistId = sample?.artistId ?: error("no sample artist id")
        val albums = withTimeout(TIMEOUT_MS) { library.artistAlbums(artistId).first { it.isNotEmpty() } }
        log("\nartistAlbums($artistId): ${albums.size}")
        albums.take(3).forEach { log("  - ${it.name} (${it.userRating})") }
    }.onFailure { log("artistAlbums FAILED: $it") }

    log("\n=== DONE ===")
    return out.toString()
}
