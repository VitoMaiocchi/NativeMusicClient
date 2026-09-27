package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest

// --- Enums for parameters ---

enum class AlbumListType(val wire: String) {
    RANDOM("random"),
    NEWEST("newest"),
    HIGHEST("highest"),
    FREQUENT("frequent"),
    RECENT("recent"),
    ALPHABETICAL_BY_NAME("alphabeticalByName"),
    ALPHABETICAL_BY_ARTIST("alphabeticalByArtist"),
    STARRED("starred"),
    BY_YEAR("byYear"),
    BY_GENRE("byGenre"),
}

enum class SubsonicFormat(val wire: String) { XML("xml"), JSON("json") }

// --- Client ---

/**
 * Subsonic XML client.
 *
 * Auth is the salted token scheme (`t=md5(password+salt)`, `s=salt`); the raw
 * password never appears in a URL. [salt] is stable per install so the URLs
 * remain valid cache keys for Coil and Media3.
 */
class Subsonic(
    baseUrl: String,
    private val username: String,
    password: String,
    private val salt: String,
    private val apiVersion: String = "1.16.1",
    private val clientName: String = "musicclient",
    private val format: SubsonicFormat = SubsonicFormat.XML,
) {
    private val baseUrl = baseUrl.trimEnd('/')
    private val token = md5(password + salt)
    private val http = OkHttpClient()

    private fun url(endpoint: String, params: Map<String, String> = emptyMap()): String {
        val auth = mapOf(
            "u" to username, "t" to token, "s" to salt,
            "v" to apiVersion, "c" to clientName, "f" to format.wire,
        )
        return "$baseUrl/rest/$endpoint?" +
                (auth + params).entries.joinToString("&") { "${it.key}=${enc(it.value)}" }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** Runs a request, raises on transport/HTTP/Subsonic errors, returns the parsed response. */
    private suspend fun fetch(
        endpoint: String,
        params: Map<String, String> = emptyMap(),
    ): Element = withContext(Dispatchers.IO) {
        val resp = http.newCall(Request.Builder().url(url(endpoint, params)).build()).execute()
        val body = resp.body?.string() ?: throw IOException("empty body for $endpoint")
        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $endpoint")
        val doc = Ksoup.parse(body)
        val status = doc.selectFirst("subsonic-response")?.attr("status")
        if (status != "ok") {
            val msg = doc.selectFirst("error")?.attr("message") ?: "unknown error"
            throw IOException("Subsonic error ($endpoint): $msg")
        }
        doc
    }

    private fun Element.list(tag: String): List<Element> =
        children().filter { it.tagName() == tag }

    // --- Reads ---

    suspend fun ping() {
        fetch("ping")
    }

    suspend fun getSong(id: String): SubsonicSongDto? =
        fetch("getSong", mapOf("id" to id)).selectFirst("song")?.toSong()

    suspend fun getAlbum(id: String): SubsonicAlbumDto? =
        fetch("getAlbum", mapOf("id" to id)).selectFirst("album")?.toAlbum()

    suspend fun getArtist(id: String): SubsonicArtistDto? =
        fetch("getArtist", mapOf("id" to id)).selectFirst("artist")?.toArtist()

    suspend fun getPlaylists(): List<SubsonicPlaylistDto> =
        fetch("getPlaylists").select("playlist").map { it.toPlaylist() }

    suspend fun getPlaylist(id: String): SubsonicPlaylistDto? {
        val el = fetch("getPlaylist", mapOf("id" to id)).selectFirst("playlist") ?: return null
        return el.toPlaylist().copy(entries = el.list("entry").map { it.toSong() })
    }

    /** `getStarred2` returns artists, albums and songs in one response. */
    suspend fun getStarred2(): SubsonicStarredDto {
        val el = fetch("getStarred2").selectFirst("starred2")
        return SubsonicStarredDto(
            artists = el?.list("artist")?.map { it.toArtist() } ?: emptyList(),
            albums = el?.list("album")?.map { it.toAlbum() } ?: emptyList(),
            songs = el?.list("song")?.map { it.toSong() } ?: emptyList(),
        )
    }

    suspend fun search3(
        query: String,
        songOffset: Int,
        songCount: Int,
        albumOffset: Int,
        albumCount: Int,
        artistOffset: Int,
        artistCount: Int,
    ): SubsonicSearchDto {
        val el = fetch(
            "search3",
            mapOf(
                "query" to query,
                "songOffset" to "$songOffset", "songCount" to "$songCount",
                "albumOffset" to "$albumOffset", "albumCount" to "$albumCount",
                "artistOffset" to "$artistOffset", "artistCount" to "$artistCount",
            ),
        ).selectFirst("searchResult3")
        return SubsonicSearchDto(
            artists = el?.list("artist")?.map { it.toArtist() } ?: emptyList(),
            albums = el?.list("album")?.map { it.toAlbum() } ?: emptyList(),
            songs = el?.list("song")?.map { it.toSong() } ?: emptyList(),
        )
    }

    suspend fun getAlbumList(
        type: AlbumListType,
        offset: Int = 0,
        size: Int = 50,
        fromYear: Int? = null,
        toYear: Int? = null,
        genre: String? = null,
        musicFolderId: String? = null,
    ): List<SubsonicAlbumDto> {
        val params = buildMap {
            put("type", type.wire)
            put("offset", "$offset")
            put("size", "$size")
            fromYear?.let { put("fromYear", "$it") }
            toYear?.let { put("toYear", "$it") }
            genre?.let { put("genre", it) }
            musicFolderId?.let { put("musicFolderId", it) }
        }
        return fetch("getAlbumList2", params).select("album").map { it.toAlbum() }
    }

    // --- Writes ---

    suspend fun setRating(id: String, rating: Int) {
        fetch("setRating", mapOf("id" to id, "rating" to "$rating"))
    }

    suspend fun star(id: String) {
        fetch("star", mapOf("id" to id))
    }

    suspend fun unstar(id: String) {
        fetch("unstar", mapOf("id" to id))
    }

    suspend fun scrobble(id: String, timeMillis: Long, submission: Boolean = true) {
        fetch(
            "scrobble",
            mapOf("id" to id, "time" to "$timeMillis", "submission" to "$submission"),
        )
    }

    // --- URL-only endpoints (binary responses, feed to Coil / ExoPlayer) ---

    fun getCoverArtUrl(coverArtId: String, size: Int? = null): String =
        url("getCoverArt", buildMap {
            put("id", coverArtId)
            size?.let { put("size", "$it") }
        })

    fun getStreamUrl(trackId: String, maxBitRate: Int? = null, format: String? = null): String =
        url("stream", buildMap {
            put("id", trackId)
            maxBitRate?.let { put("maxBitRate", "$it") }
            format?.let { put("format", it) }
        })
}

internal fun md5(input: String): String =
    MessageDigest.getInstance("MD5")
        .digest(input.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
