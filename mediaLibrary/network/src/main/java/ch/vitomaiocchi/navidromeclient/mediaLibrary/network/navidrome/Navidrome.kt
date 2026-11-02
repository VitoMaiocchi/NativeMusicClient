/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The Navidrome native REST client. It authenticates with a JWT, refreshes it from response headers and exposes the song, album, artist, playlist and admin endpoints.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

class Navidrome(
    baseUrl: String,
    private val username: String,
    private val password: String,
    private val http: OkHttpClient = OkHttpClient(),
) {
    private val baseUrl = baseUrl.trimEnd('/')
    private val loginMutex = Mutex()

    @Volatile
    private var token: String? = null

    suspend fun login(): NavidromeAuthDto {
        val body = ndJson.encodeToString(
            NavidromeCredentialsDto.serializer(),
            NavidromeCredentialsDto(username, password),
        ).jsonBody()
        val resp = http.newCall(Request.Builder().url("$baseUrl/auth/login").post(body).build()).execute()
        return resp.use { parseAuth(it) }
    }

    suspend fun createAdmin(username: String, password: String): NavidromeAuthDto {
        val body = ndJson.encodeToString(
            NavidromeCredentialsDto.serializer(),
            NavidromeCredentialsDto(username, password),
        ).jsonBody()
        val resp = http.newCall(Request.Builder().url("$baseUrl/auth/createAdmin").post(body).build()).execute()
        return resp.use { parseAuth(it) }
    }

    fun clearToken() {
        token = null
    }

    suspend fun getTranslations(query: RestQuery = RestQuery()): NavidromePage<NavidromeTranslationDto> =
        getList("/api/translation", query, ListSerializer(NavidromeTranslationDto.serializer()))

    suspend fun getTranslation(id: String): NavidromeTranslationDto =
        getOne("/api/translation", id, NavidromeTranslationDto.serializer())

    suspend fun getSongs(
        offset: Int,
        size: Int,
        sort: SongSort = SongSort.RATING,
        order: SortOrder = SortOrder.DESC,
    ): Pair<List<NavidromeSongDto>, Int> {
        val page = getSongs(RestQuery.page(offset, size, sort, order))
        return page.items to page.total
    }

    suspend fun getSongs(query: RestQuery = RestQuery()): NavidromePage<NavidromeSongDto> =
        getList("/api/song", query, ListSerializer(NavidromeSongDto.serializer()))

    suspend fun getSong(id: String): NavidromeSongDto =
        getOne("/api/song", id, NavidromeSongDto.serializer())

    suspend fun getAlbums(
        offset: Int,
        size: Int,
        sort: AlbumSort,
        order: SortOrder,
    ): Pair<List<NavidromeAlbumDto>, Int> {
        val page = getAlbums(RestQuery.page(offset, size, sort, order))
        return page.items to page.total
    }

    suspend fun getAlbums(query: RestQuery = RestQuery()): NavidromePage<NavidromeAlbumDto> =
        getList("/api/album", query, ListSerializer(NavidromeAlbumDto.serializer()))

    suspend fun getAlbum(id: String): NavidromeAlbumDto =
        getOne("/api/album", id, NavidromeAlbumDto.serializer())

    suspend fun getArtists(
        offset: Int,
        size: Int,
        sort: ArtistSort,
        order: SortOrder,
    ): Pair<List<NavidromeArtistDto>, Int> {
        val page = getArtists(RestQuery.page(offset, size, sort, order))
        return page.items to page.total
    }

    suspend fun getArtists(query: RestQuery = RestQuery()): NavidromePage<NavidromeArtistDto> =
        getList("/api/artist", query, ListSerializer(NavidromeArtistDto.serializer()))

    suspend fun getArtist(id: String): NavidromeArtistDto =
        getOne("/api/artist", id, NavidromeArtistDto.serializer())

    suspend fun uploadArtistImage(id: String, bytes: ByteArray, filename: String): NavidromeMutationDto =
        uploadImage("/api/artist/$id/image", bytes, filename)

    suspend fun deleteArtistImage(id: String): NavidromeMutationDto =
        deleteForMutation("/api/artist/$id/image", null)

    suspend fun getGenres(query: RestQuery = RestQuery()): NavidromePage<NavidromeGenreDto> =
        getList("/api/genre", query, ListSerializer(NavidromeGenreDto.serializer()))

    suspend fun getPlayers(query: RestQuery = RestQuery()): NavidromePage<NavidromePlayerDto> =
        getList("/api/player", query, ListSerializer(NavidromePlayerDto.serializer()))

    suspend fun getPlayer(id: String): NavidromePlayerDto =
        getOne("/api/player", id, NavidromePlayerDto.serializer())

    suspend fun createPlayer(player: NavidromePlayerDto): NavidromeMutationDto =
        postForMutation("/api/player", ndJson.encodeToString(NavidromePlayerDto.serializer(), player))

    suspend fun updatePlayer(id: String, player: NavidromePlayerDto): NavidromePlayerDto =
        putJson("/api/player", id, ndJson.encodeToString(NavidromePlayerDto.serializer(), player), NavidromePlayerDto.serializer())

    suspend fun deletePlayer(id: String): NavidromeMutationDto =
        deleteForMutation("/api/player", id)

    suspend fun getTranscodings(query: RestQuery = RestQuery()): NavidromePage<NavidromeTranscodingDto> =
        getList("/api/transcoding", query, ListSerializer(NavidromeTranscodingDto.serializer()))

    suspend fun getTranscoding(id: String): NavidromeTranscodingDto =
        getOne("/api/transcoding", id, NavidromeTranscodingDto.serializer())

    suspend fun createTranscoding(transcoding: NavidromeTranscodingDto): NavidromeMutationDto =
        postForMutation("/api/transcoding", ndJson.encodeToString(NavidromeTranscodingDto.serializer(), transcoding))

    suspend fun updateTranscoding(id: String, transcoding: NavidromeTranscodingDto): NavidromeTranscodingDto =
        putJson("/api/transcoding", id, ndJson.encodeToString(NavidromeTranscodingDto.serializer(), transcoding), NavidromeTranscodingDto.serializer())

    suspend fun deleteTranscoding(id: String): NavidromeMutationDto =
        deleteForMutation("/api/transcoding", id)

    suspend fun getRadios(query: RestQuery = RestQuery()): NavidromePage<NavidromeRadioDto> =
        getList("/api/radio", query, ListSerializer(NavidromeRadioDto.serializer()))

    suspend fun getRadio(id: String): NavidromeRadioDto =
        getOne("/api/radio", id, NavidromeRadioDto.serializer())

    suspend fun createRadio(radio: NavidromeRadioDto): NavidromeMutationDto =
        postForMutation("/api/radio", ndJson.encodeToString(NavidromeRadioDto.serializer(), radio))

    suspend fun updateRadio(id: String, radio: NavidromeRadioDto): NavidromeRadioDto =
        putJson("/api/radio", id, ndJson.encodeToString(NavidromeRadioDto.serializer(), radio), NavidromeRadioDto.serializer())

    suspend fun deleteRadio(id: String): NavidromeMutationDto =
        deleteForMutation("/api/radio", id)

    suspend fun uploadRadioImage(id: String, bytes: ByteArray, filename: String): NavidromeMutationDto =
        uploadImage("/api/radio/$id/image", bytes, filename)

    suspend fun deleteRadioImage(id: String): NavidromeMutationDto =
        deleteForMutation("/api/radio/$id/image", null)

    suspend fun getTags(query: RestQuery = RestQuery()): NavidromePage<NavidromeTagDto> =
        getList("/api/tag", query, ListSerializer(NavidromeTagDto.serializer()))

    suspend fun getTag(id: String): NavidromeTagDto =
        getOne("/api/tag", id, NavidromeTagDto.serializer())

    suspend fun createTag(tag: NavidromeTagDto): NavidromeMutationDto =
        postForMutation("/api/tag", ndJson.encodeToString(NavidromeTagDto.serializer(), tag))

    suspend fun updateTag(id: String, tag: NavidromeTagDto): NavidromeTagDto =
        putJson("/api/tag", id, ndJson.encodeToString(NavidromeTagDto.serializer(), tag), NavidromeTagDto.serializer())

    suspend fun deleteTag(id: String): NavidromeMutationDto =
        deleteForMutation("/api/tag", id)

    suspend fun getShares(query: RestQuery = RestQuery()): NavidromePage<NavidromeShareDto> =
        getList("/api/share", query, ListSerializer(NavidromeShareDto.serializer()))

    suspend fun getShare(id: String): NavidromeShareDto =
        getOne("/api/share", id, NavidromeShareDto.serializer())

    suspend fun createShare(share: NavidromeShareDto): NavidromeMutationDto =
        postForMutation("/api/share", ndJson.encodeToString(NavidromeShareDto.serializer(), share))

    suspend fun updateShare(id: String, share: NavidromeShareDto): NavidromeShareDto =
        putJson("/api/share", id, ndJson.encodeToString(NavidromeShareDto.serializer(), share), NavidromeShareDto.serializer())

    suspend fun deleteShare(id: String): NavidromeMutationDto =
        deleteForMutation("/api/share", id)

    suspend fun getPlaylists(query: RestQuery = RestQuery()): NavidromePage<NavidromePlaylistDto> =
        getList("/api/playlist", query, ListSerializer(NavidromePlaylistDto.serializer()))

    suspend fun getPlaylist(id: String): NavidromePlaylistDto =
        getOne("/api/playlist", id, NavidromePlaylistDto.serializer())

    suspend fun createPlaylist(playlist: NavidromePlaylistDto): NavidromeMutationDto =
        postForMutation("/api/playlist", ndJson.encodeToString(NavidromePlaylistDto.serializer(), playlist))

    suspend fun updatePlaylist(id: String, playlist: NavidromePlaylistDto): NavidromePlaylistDto =
        putJson("/api/playlist", id, ndJson.encodeToString(NavidromePlaylistDto.serializer(), playlist), NavidromePlaylistDto.serializer())

    suspend fun deletePlaylist(id: String): NavidromeMutationDto =
        deleteForMutation("/api/playlist", id)

    suspend fun importPlaylist(m3u: String): String =
        withContext(Dispatchers.IO) {
            val body = m3u.toRequestBody("text/plain".toMediaType())
            execute(Request.Builder().url("$baseUrl/api/playlist").post(body).build())
                .use { it.body?.string().orEmpty() }
        }

    suspend fun uploadPlaylistImage(id: String, bytes: ByteArray, filename: String): NavidromeMutationDto =
        uploadImage("/api/playlist/$id/image", bytes, filename)

    suspend fun deletePlaylistImage(id: String): NavidromeMutationDto =
        deleteForMutation("/api/playlist/$id/image", null)

    suspend fun getPlaylistTracks(
        playlistId: String,
        query: RestQuery = RestQuery(),
    ): NavidromePage<NavidromePlaylistTrackDto> = withContext(Dispatchers.IO) {
        execute(Request.Builder().url(query.toUrl("$baseUrl/api/playlist/$playlistId/tracks")).get().build()).use { resp ->
            val items = decodeJsonObjects(resp.body?.string().orEmpty()).map { it.toPlaylistTrack() }
            val total = resp.header("x-total-count")?.toIntOrNull() ?: items.size
            NavidromePage(items, total)
        }
    }

    suspend fun getPlaylistTrack(playlistId: String, trackId: String): NavidromePlaylistTrackDto =
        withContext(Dispatchers.IO) {
            execute(Request.Builder().url("$baseUrl/api/playlist/$playlistId/tracks/$trackId").get().build())
                .use { decodeJsonObject(it.body?.string().orEmpty()).toPlaylistTrack() }
        }

    suspend fun addToPlaylist(
        playlistId: String,
        ids: List<String> = emptyList(),
        albumIds: List<String> = emptyList(),
        artistIds: List<String> = emptyList(),
        discs: List<String> = emptyList(),
    ): NavidromeMutationDto = postForMutation(
        "/api/playlist/$playlistId/tracks",
        ndJson.encodeToString(
            AddToPlaylistPayload.serializer(),
            AddToPlaylistPayload(ids, albumIds, artistIds, discs),
        ),
    )

    suspend fun removeFromPlaylist(playlistId: String, ids: List<String>): NavidromeMutationDto =
        deleteForMutation("/api/playlist/$playlistId/tracks", null, ids.map { "id" to it })

    suspend fun removePlaylistTrack(playlistId: String, trackId: String): NavidromeMutationDto =
        deleteForMutation("/api/playlist/$playlistId/tracks/$trackId", null)

    suspend fun reorderPlaylistTrack(
        playlistId: String,
        trackId: String,
        insertBefore: Int,
    ): NavidromeMutationDto = postForMutation(
        "/api/playlist/$playlistId/tracks/$trackId",
        ndJson.encodeToString(ReorderPayload.serializer(), ReorderPayload(insertBefore.toString())),
        method = "PUT",
    )

    suspend fun getSongPlaylists(songId: String): List<NavidromePlaylistDto> =
        getList("/api/song/$songId/playlists", RestQuery(), ListSerializer(NavidromePlaylistDto.serializer())).items

    suspend fun getQueue(): NavidromePlayQueueDto =
        getOne("/api/queue", null, NavidromePlayQueueDto.serializer())

    suspend fun saveQueue(ids: List<String>, current: Int, position: Long): Unit =
        sendNoContent("POST", "/api/queue", QueuePayload(ids, current, position))

    suspend fun updateQueue(ids: List<String>? = null, current: Int? = null, position: Long? = null): Unit =
        sendNoContent("PUT", "/api/queue", QueuePayload(ids, current, position))

    suspend fun clearQueue(): Unit =
        sendNoContent("DELETE", "/api/queue", null)

    suspend fun getMissingFiles(query: RestQuery = RestQuery()): NavidromePage<NavidromeSongDto> =
        getList("/api/missing", query, ListSerializer(NavidromeSongDto.serializer()))

    suspend fun getMissingFile(id: String): NavidromeSongDto =
        getOne("/api/missing", id, NavidromeSongDto.serializer())

    suspend fun deleteMissingFiles(ids: List<String>): NavidromeMutationDto =
        deleteForMutation("/api/missing", null, ids.map { "id" to it })

    suspend fun deleteAllMissingFiles(): NavidromeMutationDto =
        deleteForMutation("/api/missing", null)

    suspend fun keepAlive(): NavidromeKeepAliveDto =
        getOne("/api/keepalive/", null, NavidromeKeepAliveDto.serializer())

    suspend fun getInsights(): NavidromeInsightsDto =
        getOne("/api/insights/", null, NavidromeInsightsDto.serializer())

    suspend fun inspect(id: String): NavidromeInspectDto =
        getOne("/api/inspect", null, NavidromeInspectDto.serializer(), listOf("id" to id))

    suspend fun getConfig(path: String = ""): NavidromeConfigDto =
        getOne("/api/config/${path.trimStart('/')}", null, NavidromeConfigDto.serializer())

    suspend fun getUsers(query: RestQuery = RestQuery()): NavidromePage<NavidromeUserDto> =
        getList("/api/user", query, ListSerializer(NavidromeUserDto.serializer()))

    suspend fun getUser(id: String): NavidromeUserDto =
        getOne("/api/user", id, NavidromeUserDto.serializer())

    suspend fun createUser(user: NavidromeUserDto): NavidromeMutationDto =
        postForMutation("/api/user", ndJson.encodeToString(NavidromeUserDto.serializer(), user))

    suspend fun updateUser(id: String, user: NavidromeUserDto): NavidromeUserDto =
        putJson("/api/user", id, ndJson.encodeToString(NavidromeUserDto.serializer(), user), NavidromeUserDto.serializer())

    suspend fun deleteUser(id: String): NavidromeMutationDto =
        deleteForMutation("/api/user", id)

    suspend fun getUserLibraries(userId: String): List<NavidromeLibraryDto> =
        getList("/api/user/$userId/library", RestQuery(), ListSerializer(NavidromeLibraryDto.serializer())).items

    suspend fun setUserLibraries(userId: String, libraryIds: List<Int>): List<NavidromeLibraryDto> =
        withContext(Dispatchers.IO) {
            val body = ndJson.encodeToString(SetUserLibrariesPayload.serializer(), SetUserLibrariesPayload(libraryIds)).jsonBody()
            execute(Request.Builder().url("$baseUrl/api/user/$userId/library").put(body).build()).use { resp ->
                ndJson.decodeFromString(ListSerializer(NavidromeLibraryDto.serializer()), resp.body?.string().orEmpty())
            }
        }

    suspend fun getLibraries(query: RestQuery = RestQuery()): NavidromePage<NavidromeLibraryDto> =
        getList("/api/library", query, ListSerializer(NavidromeLibraryDto.serializer()))

    suspend fun getLibrary(id: Int): NavidromeLibraryDto =
        getOne("/api/library", id.toString(), NavidromeLibraryDto.serializer())

    suspend fun createLibrary(library: NavidromeLibraryDto): NavidromeMutationDto =
        postForMutation("/api/library", ndJson.encodeToString(NavidromeLibraryDto.serializer(), library))

    suspend fun updateLibrary(id: Int, library: NavidromeLibraryDto): NavidromeLibraryDto =
        putJson("/api/library", id.toString(), ndJson.encodeToString(NavidromeLibraryDto.serializer(), library), NavidromeLibraryDto.serializer())

    suspend fun deleteLibrary(id: Int): NavidromeMutationDto =
        deleteForMutation("/api/library", id.toString())

    suspend fun getPlugins(query: RestQuery = RestQuery()): NavidromePage<NavidromePluginDto> =
        getList("/api/plugin", query, ListSerializer(NavidromePluginDto.serializer()))

    suspend fun getPlugin(id: String): NavidromePluginDto =
        getOne("/api/plugin", id, NavidromePluginDto.serializer())

    suspend fun updatePlugin(id: String, update: NavidromePluginUpdateDto): NavidromePluginDto =
        putJson("/api/plugin", id, ndJson.encodeToString(NavidromePluginUpdateDto.serializer(), update), NavidromePluginDto.serializer())

    suspend fun rescanPlugins(): NavidromeMutationDto =
        postForMutation("/api/plugin/rescan", "{}")

    fun events(): Flow<String> = callbackFlow {
        val request = Request.Builder()
            .url("$baseUrl/api/events")
            .header("Accept", "text/event-stream")
            .header("x-nd-authorization", "Bearer ${ensureTokenBlocking()}")
            .build()
        val call = http.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        close(IOException("HTTP ${resp.code} for /api/events"))
                        return
                    }
                    val source = resp.body?.source()
                    if (source == null) {
                        close(IOException("empty SSE body"))
                        return
                    }
                    val data = StringBuilder()
                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        when {
                            line.startsWith("data:") -> data.append(line.removePrefix("data:").trim())
                            line.isEmpty() && data.isNotEmpty() -> {
                                trySend(data.toString())
                                data.clear()
                            }
                        }
                    }
                    close()
                }
            }
        })
        awaitClose { call.cancel() }
    }

    private suspend fun <T> getList(
        path: String,
        query: RestQuery,
        serializer: KSerializer<List<T>>,
    ): NavidromePage<T> = withContext(Dispatchers.IO) {
        execute(Request.Builder().url(query.toUrl("$baseUrl$path")).get().build()).use { resp ->
            val items = ndJson.decodeFromString(serializer, resp.body?.string().orEmpty())
            val total = resp.header("x-total-count")?.toIntOrNull() ?: items.size
            NavidromePage(items, total)
        }
    }

    private suspend fun <T> getOne(
        path: String,
        id: String?,
        serializer: KSerializer<T>,
        params: List<Pair<String, String>> = emptyList(),
    ): T = withContext(Dispatchers.IO) {
        val base = if (id != null) "$baseUrl$path/$id" else "$baseUrl$path"
        val url = params.fold(base.toHttpUrl().newBuilder()) { b, (k, v) -> b.addQueryParameter(k, v) }.build()
        execute(Request.Builder().url(url).get().build()).use { resp ->
            ndJson.decodeFromString(serializer, resp.body?.string().orEmpty())
        }
    }

    private suspend fun <T> putJson(
        path: String,
        id: String,
        body: String,
        serializer: KSerializer<T>,
    ): T = withContext(Dispatchers.IO) {
        execute(Request.Builder().url("$baseUrl$path/$id").put(body.jsonBody()).build()).use { resp ->
            ndJson.decodeFromString(serializer, resp.body?.string().orEmpty())
        }
    }

    private suspend fun postForMutation(
        path: String,
        body: String,
        method: String = "POST",
    ): NavidromeMutationDto = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("$baseUrl$path").method(method, body.jsonBody()).build()
        execute(request).use { resp ->
            ndJson.decodeFromString(NavidromeMutationDto.serializer(), resp.body?.string().orEmpty().ifBlank { "{}" })
        }
    }

    private suspend fun deleteForMutation(
        path: String,
        id: String?,
        params: List<Pair<String, String>> = emptyList(),
    ): NavidromeMutationDto = withContext(Dispatchers.IO) {
        val base = if (id != null) "$baseUrl$path/$id" else "$baseUrl$path"
        val url = params.fold(base.toHttpUrl().newBuilder()) { b, (k, v) -> b.addQueryParameter(k, v) }.build()
        execute(Request.Builder().url(url).delete().build()).use { resp ->
            ndJson.decodeFromString(NavidromeMutationDto.serializer(), resp.body?.string().orEmpty().ifBlank { "{}" })
        }
    }

    private suspend fun sendNoContent(method: String, path: String, payload: QueuePayload?): Unit =
        withContext(Dispatchers.IO) {
            val body = payload?.let { ndJson.encodeToString(QueuePayload.serializer(), it).jsonBody() }
            val builder = Request.Builder().url("$baseUrl$path")
            when (method) {
                "POST" -> builder.post(body ?: "{}".jsonBody())
                "PUT" -> builder.put(body ?: "{}".jsonBody())
                "DELETE" -> builder.delete(body)
            }
            execute(builder.build()).close()
        }

    private suspend fun uploadImage(path: String, bytes: ByteArray, filename: String): NavidromeMutationDto =
        withContext(Dispatchers.IO) {
            val part = bytes.toRequestBody("application/octet-stream".toMediaType())
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("image", filename, part)
                .build()
            execute(Request.Builder().url("$baseUrl$path").post(multipart).build()).use { resp ->
                ndJson.decodeFromString(NavidromeMutationDto.serializer(), resp.body?.string().orEmpty().ifBlank { "{}" })
            }
        }

    private suspend fun execute(request: Request, retry: Boolean = true): Response {
        val authed = request.newBuilder()
            .header("x-nd-authorization", "Bearer ${ensureToken()}")
            .build()
        val resp = http.newCall(authed).execute()

        if (resp.code == 401 && retry) {
            resp.close()
            token = null
            return execute(request, retry = false)
        }
        if (!resp.isSuccessful) {
            val code = resp.code
            val detail = resp.body?.string().orEmpty().take(300)
            resp.close()
            throw IOException("HTTP $code for ${request.url}$detail")
        }
        resp.header("x-nd-authorization")?.let { token = it.removePrefix("Bearer ") }
        return resp
    }

    private suspend fun ensureToken(): String = token ?: loginMutex.withLock {
        token ?: login().token ?: throw IOException("Navidrome login failed")
    }

    private fun ensureTokenBlocking(): String {
        token?.let { return it }
        val body = ndJson.encodeToString(
            NavidromeCredentialsDto.serializer(),
            NavidromeCredentialsDto(username, password),
        ).jsonBody()
        return http.newCall(Request.Builder().url("$baseUrl/auth/login").post(body).build()).execute().use { resp ->
            val auth = if (resp.isSuccessful) {
                ndJson.decodeFromString(NavidromeAuthDto.serializer(), resp.body?.string().orEmpty())
            } else {
                throw IOException("login HTTP ${resp.code}")
            }
            auth.token?.also { token = it } ?: throw IOException("Navidrome login failed")
        }
    }

    private fun parseAuth(resp: Response): NavidromeAuthDto {
        if (!resp.isSuccessful) {
            val code = resp.code
            val detail = resp.body?.string().orEmpty().take(300)
            throw IOException("login HTTP $code$detail")
        }
        val auth = ndJson.decodeFromString(NavidromeAuthDto.serializer(), resp.body?.string().orEmpty())
        auth.token?.let { token = it }
        return auth
    }

    private fun decodeJsonObjects(body: String): List<JsonObject> =
        ndJson.decodeFromString(ListSerializer(JsonObject.serializer()), body.ifBlank { "[]" })

    private fun decodeJsonObject(body: String): JsonObject =
        ndJson.decodeFromString(JsonObject.serializer(), body.ifBlank { "{}" })

    private fun JsonObject.toPlaylistTrack(): NavidromePlaylistTrackDto = NavidromePlaylistTrackDto(
        id = stringValue("id"),
        mediaFileId = stringValue("mediaFileId"),
        playlistId = stringValue("playlistId"),
        mediaFile = ndJson.decodeFromString(NavidromeSongDto.serializer(), toString()),
    )

    private fun JsonObject.stringValue(key: String): String = this[key]?.toString()?.trim('"').orEmpty()

    private fun String.jsonBody(): RequestBody = toRequestBody("application/json".toMediaType())

    @Serializable
    private data class QueuePayload(
        val ids: List<String>? = null,
        val current: Int? = null,
        val position: Long? = null,
    )

    @Serializable
    private data class AddToPlaylistPayload(
        val ids: List<String> = emptyList(),
        val albumIds: List<String> = emptyList(),
        val artistIds: List<String> = emptyList(),
        val discs: List<String> = emptyList(),
    )

    @Serializable
    private data class ReorderPayload(
        @SerialName("insert_before") val insertBefore: String,
    )

    @Serializable
    private data class SetUserLibrariesPayload(
        val libraryIds: List<Int>,
    )
}
