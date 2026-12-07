/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Implements the native Navidrome login and paged, sorted, filtered collection endpoints.
*/

@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.Page
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal class NavidromeApi(
    baseUrl: String,
    private val username: String,
    private val password: String,
) {
    private val base = baseUrl.trimEnd('/')
    private val loginMutex = Mutex()

    @Volatile
    private var token: String? = null

    suspend fun songs(
        list: ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList.Library,
        offset: Int,
        size: Int,
    ): Page<NavidromeSongDto> = getPage(
        path = "/api/song",
        offset = offset,
        size = size,
        sort = list.sortType.toSongSort(),
        order = list.sortOrder,
        filterKey = "title",
        query = list.query,
    )

    suspend fun albums(
        list: ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList.Library,
        offset: Int,
        size: Int,
    ): Page<NavidromeAlbumDto> = getPage(
        path = "/api/album",
        offset = offset,
        size = size,
        sort = list.sortType.toAlbumSort(),
        order = list.sortOrder,
        filterKey = "name",
        query = list.query,
    )

    suspend fun artists(
        list: ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList.Library,
        offset: Int,
        size: Int,
    ): Page<NavidromeArtistDto> = getPage(
        path = "/api/artist",
        offset = offset,
        size = size,
        sort = list.sortType.toArtistSort(),
        order = list.sortOrder,
        filterKey = "name",
        query = list.query,
    )

    suspend fun loginIfNeeded() {
        if (token != null) return
        loginMutex.withLock {
            if (token == null) login()
        }
    }

    private suspend fun login() = withContext(Dispatchers.IO) {
        val payload = apiJson.encodeToString(
            NavidromeCredentialsDto.serializer(),
            NavidromeCredentialsDto(username, password),
        )
        val request = Request.Builder()
            .url("$base/auth/login")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        apiHttpClient.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("Navidrome login HTTP ${response.code}")
            val body = response.body ?: throw IOException("Navidrome login returned no body")
            val auth = apiJson.decodeFromStream<NavidromeAuthDto>(body.byteStream())
            token = auth.token ?: throw IOException("Navidrome login returned no token")
        }
    }

    private suspend inline fun <reified T> getPage(
        path: String,
        offset: Int,
        size: Int,
        sort: String,
        order: SortOrder,
        filterKey: String,
        query: String,
    ): Page<T> = withContext(Dispatchers.IO) {
        val builder = "$base$path".toHttpUrl().newBuilder()
            .addQueryParameter("_start", offset.toString())
            .addQueryParameter("_end", (offset + size).toString())
            .addQueryParameter("_sort", sort)
            .addQueryParameter("_order", order.toWire())
        if (query.isNotBlank()) builder.addQueryParameter(filterKey, query)
        execute(Request.Builder().url(builder.build()).get().build()).use { response ->
            val body = response.body ?: throw IOException("empty Navidrome body for $path")
            val items = apiJson.decodeFromStream<List<T>>(body.byteStream())
            val total = response.header("X-Total-Count")?.toIntOrNull() ?: items.size
            Page(items, total)
        }
    }

    private suspend fun execute(request: Request, retry: Boolean = true): Response =
        withContext(Dispatchers.IO) {
            loginIfNeeded()
            val current = token ?: throw IOException("Navidrome not authenticated")
            val authed = request.newBuilder()
                .header("x-nd-authorization", "Bearer $current")
                .build()
            val response = apiHttpClient.newCall(authed).await()
            if (response.code == 401 && retry) {
                response.close()
                token = null
                return@withContext execute(request, retry = false)
            }
            if (!response.isSuccessful) {
                val code = response.code
                response.close()
                throw IOException("HTTP $code for ${request.url}")
            }
            response.header("x-nd-authorization")?.let { token = it.removePrefix("Bearer ").trim() }
            response
        }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}

private fun SortOrder.toWire(): String = when (this) {
    SortOrder.ASCENDING -> "ASC"
    SortOrder.DESCENDING -> "DESC"
}

private fun SortType.toSongSort(): String = when (this) {
    SortType.RECENTLY_ADDED -> "createdAt"
    SortType.RECENTLY_LISTENED -> "playDate"
    SortType.TOP_RATED -> "rating"
    SortType.MOST_PLAYED -> "playCount"
    SortType.STARRED_DATE -> "starredAt"
}

private fun SortType.toAlbumSort(): String = when (this) {
    SortType.RECENTLY_ADDED -> "recently_added"
    SortType.RECENTLY_LISTENED -> "playDate"
    SortType.TOP_RATED -> "rating"
    SortType.MOST_PLAYED -> "playCount"
    SortType.STARRED_DATE -> "starredAt"
}

private fun SortType.toArtistSort(): String = when (this) {
    SortType.RECENTLY_ADDED -> "recently_added"
    SortType.RECENTLY_LISTENED -> "playDate"
    SortType.TOP_RATED -> "rating"
    SortType.MOST_PLAYED -> "playCount"
    SortType.STARRED_DATE -> "starredAt"
}
