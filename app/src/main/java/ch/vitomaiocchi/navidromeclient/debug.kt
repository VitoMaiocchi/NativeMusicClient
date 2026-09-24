package ch.vitomaiocchi.navidromeclient

import ch.vitomaiocchi.navidromeclient.data.remote.navidrome.Navidrome
import ch.vitomaiocchi.navidromeclient.data.remote.navidrome.SongSort
import ch.vitomaiocchi.navidromeclient.data.remote.navidrome.SortOrder
import ch.vitomaiocchi.navidromeclient.data.remote.subsonic.AlbumListType
import ch.vitomaiocchi.navidromeclient.data.remote.subsonic.Subsonic
import ch.vitomaiocchi.navidromeclient.BuildConfig

private const val BASE_URL = BuildConfig.SUBSONIC_URL
private const val USER     = BuildConfig.SUBSONIC_USER
private const val PASS     = BuildConfig.SUBSONIC_PASSWORD

suspend fun runApiSmokeTest(): String {
    val out = StringBuilder()
    fun log(s: String) { out.append(s).append('\n') }

    val nd = Navidrome(BASE_URL, USER, PASS)
    val sub = Subsonic(BASE_URL, USER, PASS)

    // ---------- Navidrome ----------
    log("=== NAVIDROME ===\n")

    runCatching {
        val (items, total) = nd.getSongs(0, 5, SongSort.RATING, SortOrder.DESC)
        log("getSongs(rating DESC): ${items.size} items, total=$total")
        items.forEach { log("  - ${it.title} / ${it.artist} (rating=${it.rating})") }
    }.onFailure { log("getSongs FAILED: $it") }

    runCatching {
        val (items, total) = nd.getSongs(0, 5, SongSort.PLAY_DATE, SortOrder.DESC)
        log("\ngetSongs(playDate DESC): ${items.size} items, total=$total")
        items.forEach { log("  - ${it.title} (played=${it.playDate})") }
    }.onFailure { log("getSongs(playDate) FAILED: $it") }

    runCatching {
        val (items, _) = nd.getSongs(0, 5, SongSort.RECENTLY_ADDED, SortOrder.DESC)
        log("\ngetSongs(recently_added): ${items.size} items")
        items.forEach { log("  - ${it.title} (created=${it.createdAt})") }
    }.onFailure { log("getSongs(recently_added) FAILED: $it") }

    runCatching {
        val (items, _) = nd.getSongs(0, 5, SongSort.PLAY_COUNT, SortOrder.DESC)
        log("\ngetSongs(playCount DESC): ${items.size} items")
        items.forEach { log("  - ${it.title} (plays=${it.playCount})") }
    }.onFailure { log("getSongs(playCount) FAILED: $it") }

    // ---------- Subsonic ----------
    log("\n=== SUBSONIC ===\n")

    runCatching {
        val s = sub.getStarred()
        log("getStarred: ${s.size} songs")
        s.take(5).forEach { log("  - ${it.title} / ${it.artist}") }
    }.onFailure { log("getStarred FAILED: $it") }

    runCatching {
        val p = sub.getPlaylists()
        log("\ngetPlaylists: ${p.size} playlists")
        p.take(5).forEach { log("  - ${it.name} (${it.songCount} songs)") }

        p.firstOrNull()?.let { first ->
            val full = sub.getPlaylist(first.id)
            log("\ngetPlaylist(${first.name}): ${full?.entries?.size ?: 0} entries")
            full?.entries?.take(3)?.forEach { log("  - ${it.title}") }
        }
    }.onFailure { log("playlists FAILED: $it") }

    runCatching {
        val albums = sub.getAlbumList(AlbumListType.HIGHEST, 0, 5)
        log("\ngetAlbumList(highest): ${albums.size} albums")
        albums.forEach { log("  - ${it.name} / ${it.artist} (songs=${it.songCount})") }

        albums.firstOrNull()?.let { first ->
            val full = sub.getAlbum(first.id)
            log("\ngetAlbum(${first.name}): ${full?.songs?.size ?: 0} songs")
            full?.songs?.take(3)?.forEach { log("  - ${it.title}") }
        }
    }.onFailure { log("albumList FAILED: $it") }

    runCatching {
        val albums = sub.getAlbumList(AlbumListType.ALPHABETICAL_BY_NAME, 0, 5)
        val artistId = albums.firstOrNull()?.artistId
        if (artistId != null) {
            val a = sub.getArtist(artistId)
            log("\ngetArtist(${a?.name}): ${a?.albums?.size ?: 0} albums")
            a?.albums?.take(3)?.forEach { log("  - ${it.name} (${it.year})") }
        } else {
            log("\ngetArtist skipped: no artistId")
        }
    }.onFailure { log("artist FAILED: $it") }

    // ---------- URL builders ----------
    runCatching {
        log("\n=== URLS ===\n")
        val songs = sub.getStarred()
        songs.firstOrNull()?.let { s ->
            log("cover: ${sub.getCoverArtUrl(s.coverArt ?: "", 300)}")
            log("stream: ${sub.getStreamUrl(s.id)}")
        }
    }.onFailure { log("url test FAILED: $it") }

    log("\n=== DONE ===")
    return out.toString()
}