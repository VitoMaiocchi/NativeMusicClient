package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/** Values accepted by Navidrome's `_sort` query parameter for GET /api/song. */
enum class SongSort(val wire: String) {
    PLAY_DATE("playDate"),
    RECENTLY_ADDED("recently_added"),
    RATING("rating"),
    PLAY_COUNT("playCount"),
    STARRED("starred"),
    TITLE("title"),
    ARTIST("artist"),
    ALBUM("album"),
    DURATION("duration"),
    YEAR("year"),
    RANDOM("random"),
}

/** Values accepted by GET /api/album `_sort`. */
enum class AlbumSort(val wire: String) {
    RECENTLY_ADDED("recently_added"),
    PLAY_DATE("playDate"),
    AVERAGE_RATING("averageRating"),
    PLAY_COUNT("playCount"),
    STARRED("starred"),
    NAME("name"),
}

/** Values accepted by GET /api/artist `_sort`. */
enum class ArtistSort(val wire: String) {
    RECENTLY_ADDED("recently_added"),
    PLAY_DATE("playDate"),
    PLAY_COUNT("playCount"),
    STARRED("starred"),
    NAME("name"),
}

enum class SortOrder(val wire: String) {
    ASC("ASC"),
    DESC("DESC"),
}

private val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

@Serializable private data class LoginRequest(val username: String, val password: String)
@Serializable private data class LoginResponse(val token: String)

/**
 * Navidrome native API client (JSON, unstable).
 * [baseUrl] without a trailing slash, e.g. "https://music.example.com".
 */
class Navidrome(
    baseUrl: String,
    private val username: String,
    private val password: String,
) {
    private val baseUrl = baseUrl.trimEnd('/')
    private val http = OkHttpClient()
    private val loginMutex = Mutex()

    @Volatile private var token: String? = null

    suspend fun getSongs(
        offset: Int,
        size: Int,
        sort: SongSort = SongSort.RATING,
        order: SortOrder = SortOrder.DESC,
    ): Pair<List<NavidromeSongDto>, Int> =
        getList("/api/song", offset, size, sort.wire, order, ListSerializer(NavidromeSongDto.serializer()))

    suspend fun getAlbums(
        offset: Int,
        size: Int,
        sort: AlbumSort,
        order: SortOrder,
    ): Pair<List<NavidromeAlbumDto>, Int> =
        getList("/api/album", offset, size, sort.wire, order, ListSerializer(NavidromeAlbumDto.serializer()))

    suspend fun getArtists(
        offset: Int,
        size: Int,
        sort: ArtistSort,
        order: SortOrder,
    ): Pair<List<NavidromeArtistDto>, Int> =
        getList("/api/artist", offset, size, sort.wire, order, ListSerializer(NavidromeArtistDto.serializer()))

    private suspend fun <T> getList(
        path: String,
        offset: Int,
        size: Int,
        sort: String,
        order: SortOrder,
        serializer: KSerializer<List<T>>,
    ): Pair<List<T>, Int> = withContext(Dispatchers.IO) {
        val url = "$baseUrl$path?_sort=$sort&_order=${order.wire}&_start=$offset&_end=${offset + size}"
        val resp = request(url)
        try {
            val items = json.decodeFromString(serializer, resp.body.string())
            val total = resp.header("x-total-count")?.toIntOrNull() ?: items.size
            items to total
        } finally {
            resp.close()
        }
    }

    private suspend fun request(url: String, retry: Boolean = true): Response {
        val req = Request.Builder()
            .url(url)
            .header("x-nd-authorization", "Bearer ${ensureToken()}")
            .build()
        val resp = http.newCall(req).execute()

        if (resp.code == 401 && retry) {
            resp.close()
            token = null
            return request(url, retry = false)
        }
        if (!resp.isSuccessful) {
            resp.close()
            throw IOException("HTTP ${resp.code} for $url")
        }

        resp.header("x-nd-authorization")?.let { token = it.removePrefix("Bearer ") }
        return resp
    }

    private suspend fun ensureToken(): String = token ?: loginMutex.withLock {
        token ?: login()
    }

    private fun login(): String {
        val body = json.encodeToString(LoginRequest(username, password))
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("$baseUrl/auth/login").post(body).build()
        val resp = http.newCall(req).execute()
        if (!resp.isSuccessful) {
            resp.close()
            throw IOException("login HTTP ${resp.code}")
        }
        return json.decodeFromString(LoginResponse.serializer(), resp.body.string())
            .token.also { token = it }
    }
}
