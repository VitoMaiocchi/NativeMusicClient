/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Implements the Subsonic REST calls, salted-token URLs and JSON response checking.
*/

@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

internal class SubsonicApiException(
    val code: Int,
    message: String,
) : IOException(message)

internal class SubsonicApi(
    baseUrl: String,
    private val username: String,
    private val password: String,
    private val saltProvider: () -> String,
) {
    private val base = baseUrl.trimEnd('/')
    private val token by lazy { md5(password + saltProvider()) }

    suspend fun ping(): Unit {
        checked(raw("ping", emptyMap()), "ping")
    }

    suspend fun getSong(id: String): SubsonicSongDto? {
        val response = raw("getSong", mapOf("id" to id))
        if (response.status != "ok") return notFoundOrThrow(response, "getSong")
        return response.song
    }

    suspend fun getAlbum(id: String): SubsonicAlbumDto? {
        val response = raw("getAlbum", mapOf("id" to id))
        if (response.status != "ok") return notFoundOrThrow(response, "getAlbum")
        return response.album
    }

    suspend fun getArtist(id: String): SubsonicArtistDto? {
        val response = raw("getArtist", mapOf("id" to id))
        if (response.status != "ok") return notFoundOrThrow(response, "getArtist")
        return response.artist
    }

    suspend fun getPlaylist(id: String): SubsonicPlaylistDto? {
        val response = raw("getPlaylist", mapOf("id" to id))
        if (response.status != "ok") return notFoundOrThrow(response, "getPlaylist")
        return response.playlist
    }

    suspend fun getPlaylists(): List<SubsonicPlaylistDto> {
        val response = checked(raw("getPlaylists", emptyMap()), "getPlaylists")
        return response.playlists?.playlist.orEmpty()
    }

    suspend fun getStarred2(): SubsonicStarredDto {
        val response = checked(raw("getStarred2", emptyMap()), "getStarred2")
        return response.starred2 ?: SubsonicStarredDto()
    }

    suspend fun setRating(id: String, rating: Int) {
        checked(raw("setRating", mapOf("id" to id, "rating" to rating.toString())), "setRating")
    }

    suspend fun setStarred(id: String, starred: Boolean) {
        val method = if (starred) "star" else "unstar"
        checked(raw(method, mapOf("id" to id)), method)
    }

    suspend fun scrobble(id: String, timestampMillis: Long) {
        checked(
            raw(
                "scrobble",
                mapOf(
                    "id" to id,
                    "time" to timestampMillis.toString(),
                    "submission" to "true",
                ),
            ),
            "scrobble",
        )
    }

    fun coverArtUrl(coverArtId: String, size: Int): String =
        url("getCoverArt", mapOf("id" to coverArtId, "size" to size.toString()))

    fun streamUrl(trackId: String): String = url("stream", mapOf("id" to trackId))

    private suspend fun raw(method: String, params: Map<String, String>): SubsonicResponse =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url(method, params)).get().build()
            apiHttpClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $method")
                val body = response.body ?: throw IOException("empty body for $method")
                apiJson.decodeFromStream<SubsonicEnvelope>(body.byteStream()).response
            }
        }

    private fun checked(response: SubsonicResponse, method: String): SubsonicResponse {
        if (response.status != "ok") {
            throw SubsonicApiException(
                response.error?.code ?: -1,
                response.error?.message ?: "Subsonic error in $method",
            )
        }
        return response
    }

    private fun <T> notFoundOrThrow(response: SubsonicResponse, method: String): T? {
        if (response.error?.code == 70) return null
        throw SubsonicApiException(
            response.error?.code ?: -1,
            response.error?.message ?: "Subsonic error in $method",
        )
    }

    private fun url(method: String, params: Map<String, String>): String {
        val builder = "$base/rest/$method".toHttpUrl().newBuilder()
        builder.addQueryParameter("u", username)
        builder.addQueryParameter("t", token)
        builder.addQueryParameter("s", saltProvider())
        builder.addQueryParameter("v", "1.16.1")
        builder.addQueryParameter("c", "NavidromeClient")
        builder.addQueryParameter("f", "json")
        params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    private fun md5(input: String): String =
        MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
