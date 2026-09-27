package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/**
 * Values accepted by Navidrome's `_sort` query parameter for GET /api/song.
 * The wire value is the camelCase [wire] string.
 */
enum class SongSort(val wire: String) {
    PLAY_DATE("playDate"),
    RECENTLY_ADDED("recently_added"),
    RATING("rating"),
    PLAY_COUNT("playCount"),
    TITLE("title"),
    ARTIST("artist"),
    ALBUM("album"),
    DURATION("duration"),
    YEAR("year"),
    RANDOM("random"),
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
 * [baseUrl] without trailing slash, e.g. "https://nd.vito.best".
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
    ): Pair<List<NavidromeSongDto>, Int> = withContext(Dispatchers.IO) {
        val params = buildList {
            add("_sort=${sort.wire}")
            add("_order=${order.wire}")
            add("_start=$offset")
            add("_end=${offset + size}")
        }.joinToString("&")

        val resp = request("$baseUrl/api/song?$params")
        val items = json.decodeFromString<List<NavidromeSongDto>>(resp.body!!.string())
        val total = resp.header("x-total-count")?.toIntOrNull() ?: 0
        items to total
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
        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")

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
        if (!resp.isSuccessful) throw IOException("login HTTP ${resp.code}")
        return json.decodeFromString<LoginResponse>(resp.body.string())
            .token.also { token = it }
    }
}