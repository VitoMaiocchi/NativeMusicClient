package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.subsonic
import com.fleeksoft.ksoup.Ksoup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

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

class Subsonic(
    baseUrl: String,
    private val username: String,
    private val password: String,
    private val apiVersion: String = "1.16.1",
    private val clientName: String = "musicclient",
    private val format: SubsonicFormat = SubsonicFormat.XML,
) {
    private val baseUrl = baseUrl.trimEnd('/')
    private val http = OkHttpClient()

    private fun url(endpoint: String, params: Map<String, String> = emptyMap()): String {
        val auth = mapOf(
            "u" to username, "p" to password,
            "v" to apiVersion, "c" to clientName, "f" to format.wire,
        )
        return "$baseUrl/rest/$endpoint?" +
                (auth + params).entries.joinToString("&") { "${it.key}=${it.value}" }
    }

    private suspend fun fetchXml(
        endpoint: String,
        params: Map<String, String> = emptyMap(),
    ): String = withContext(Dispatchers.IO) {
        val resp = http.newCall(Request.Builder().url(url(endpoint, params)).build()).execute()
        val body = resp.body?.string() ?: throw IOException("empty body for $endpoint")
        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $endpoint")
        val doc = Ksoup.parse(body)
        val status = doc.selectFirst("subsonic-response")?.attr("status")
        if (status != "ok") {
            val msg = doc.selectFirst("error")?.attr("message") ?: "unknown error"
            throw IOException("Subsonic error ($endpoint): $msg")
        }
        body
    }

    // --- Endpoints used in Flutter ---

    suspend fun getStarred(): List<SubsonicSongDto> {
        val xml = fetchXml("getStarred")
        return Ksoup.parse(xml).select("song").map { it.toSong() }
    }

    suspend fun getPlaylists(): List<SubsonicPlaylistDto> {
        val xml = fetchXml("getPlaylists")
        return Ksoup.parse(xml).select("playlist").map { it.toPlaylist() }
    }

    suspend fun getPlaylist(id: String): SubsonicPlaylistDto? {
        val xml = fetchXml("getPlaylist", mapOf("id" to id))
        val el = Ksoup.parse(xml).selectFirst("playlist") ?: return null
        return el.toPlaylist().copy(entries = el.select("entry").map { it.toSong() })
    }

    suspend fun getAlbum(id: String): SubsonicAlbumDto? {
        val xml = fetchXml("getAlbum", mapOf("id" to id))
        return Ksoup.parse(xml).selectFirst("album")?.toAlbum()
    }

    suspend fun getArtist(id: String): SubsonicArtistDto? {
        val xml = fetchXml("getArtist", mapOf("id" to id))
        return Ksoup.parse(xml).selectFirst("artist")?.toArtist()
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
        val xml = fetchXml("getAlbumList", params)
        return Ksoup.parse(xml).select("album").map { it.toAlbum() }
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