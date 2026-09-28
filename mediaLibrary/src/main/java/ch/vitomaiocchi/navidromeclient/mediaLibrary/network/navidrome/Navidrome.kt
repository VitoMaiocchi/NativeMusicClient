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

/**
 * Complete Navidrome native (REST) API client.
 *
 * Auth is a JWT obtained from `POST /auth/login`; every other call sends it as
 * `X-Nd-Authorization: Bearer <token>`. The server rotates the token through the
 * `X-Nd-Authorization` response header, which is captured here. A `401` clears
 * the cached token and retries once.
 *
 * Admin-only endpoints (`/user`, `/library`, `/inspect`, `/config`, `/plugin`,
 * `/user/{id}/library`) are exposed too; they simply fail with `403` for
 * non-admin accounts.
 *
 * @param baseUrl server root without a trailing slash, e.g. `https://music.example.com`.
 */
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

    // ------------------------------------------------------------------ auth

    /** `POST /auth/login`. Also refreshes the cached bearer token. */
    suspend fun login(): NavidromeAuthDto {
        val body = ndJson.encodeToString(
            NavidromeCredentialsDto.serializer(),
            NavidromeCredentialsDto(username, password),
        ).jsonBody()
        val resp = http.newCall(Request.Builder().url("$baseUrl/auth/login").post(body).build()).execute()
        return resp.use { parseAuth(it) }
    }

    /**
     * `POST /auth/createAdmin`. Only succeeds while the server has no users; the
     * supplied credentials are used for the new admin, not the ones this client
     * was constructed with.
     */
    suspend fun createAdmin(username: String, password: String): NavidromeAuthDto {
        val body = ndJson.encodeToString(
            NavidromeCredentialsDto.serializer(),
            NavidromeCredentialsDto(username, password),
        ).jsonBody()
        val resp = http.newCall(Request.Builder().url("$baseUrl/auth/createAdmin").post(body).build()).execute()
        return resp.use { parseAuth(it) }
    }

    /** Forgets the cached bearer token; the next call logs in again. */
    fun clearToken() {
        token = null
    }

    // ------------------------------------------------------------ translations

    /** `GET /api/translation` (public). */
    suspend fun getTranslations(query: RestQuery = RestQuery()): NavidromePage<NavidromeTranslationDto> =
        getList("/api/translation", query, ListSerializer(NavidromeTranslationDto.serializer()))

    /** `GET /api/translation/{id}` (public). */
    suspend fun getTranslation(id: String): NavidromeTranslationDto =
        getOne("/api/translation", id, NavidromeTranslationDto.serializer())

    // ------------------------------------------------------------------ songs

    /** Backwards-compatible paged accessor: `GET /api/song`. */
    suspend fun getSongs(
        offset: Int,
        size: Int,
        sort: SongSort = SongSort.RATING,
        order: SortOrder = SortOrder.DESC,
    ): Pair<List<NavidromeSongDto>, Int> {
        val page = getSongs(RestQuery.page(offset, size, sort, order))
        return page.items to page.total
    }

    /** `GET /api/song` with full query options (paging, sort, filters). */
    suspend fun getSongs(query: RestQuery = RestQuery()): NavidromePage<NavidromeSongDto> =
        getList("/api/song", query, ListSerializer(NavidromeSongDto.serializer()))

    /** `GET /api/song/{id}`. */
    suspend fun getSong(id: String): NavidromeSongDto =
        getOne("/api/song", id, NavidromeSongDto.serializer())

    // ----------------------------------------------------------------- albums

    /** Backwards-compatible paged accessor: `GET /api/album`. */
    suspend fun getAlbums(
        offset: Int,
        size: Int,
        sort: AlbumSort,
        order: SortOrder,
    ): Pair<List<NavidromeAlbumDto>, Int> {
        val page = getAlbums(RestQuery.page(offset, size, sort, order))
        return page.items to page.total
    }

    /** `GET /api/album` with full query options. */
    suspend fun getAlbums(query: RestQuery = RestQuery()): NavidromePage<NavidromeAlbumDto> =
        getList("/api/album", query, ListSerializer(NavidromeAlbumDto.serializer()))

    /** `GET /api/album/{id}`. */
    suspend fun getAlbum(id: String): NavidromeAlbumDto =
        getOne("/api/album", id, NavidromeAlbumDto.serializer())

    // ---------------------------------------------------------------- artists

    /** Backwards-compatible paged accessor: `GET /api/artist`. */
    suspend fun getArtists(
        offset: Int,
        size: Int,
        sort: ArtistSort,
        order: SortOrder,
    ): Pair<List<NavidromeArtistDto>, Int> {
        val page = getArtists(RestQuery.page(offset, size, sort, order))
        return page.items to page.total
    }

    /** `GET /api/artist` with full query options. */
    suspend fun getArtists(query: RestQuery = RestQuery()): NavidromePage<NavidromeArtistDto> =
        getList("/api/artist", query, ListSerializer(NavidromeArtistDto.serializer()))

    /** `GET /api/artist/{id}`. */
    suspend fun getArtist(id: String): NavidromeArtistDto =
        getOne("/api/artist", id, NavidromeArtistDto.serializer())

    /** `POST /api/artist/{id}/image` (multipart field `image`). */
    suspend fun uploadArtistImage(id: String, bytes: ByteArray, filename: String): NavidromeMutationDto =
        uploadImage("/api/artist/$id/image", bytes, filename)

    /** `DELETE /api/artist/{id}/image`. */
    suspend fun deleteArtistImage(id: String): NavidromeMutationDto =
        deleteForMutation("/api/artist/$id/image", null)

    // ----------------------------------------------------------------- genres

    /** `GET /api/genre`. Read-only. */
    suspend fun getGenres(query: RestQuery = RestQuery()): NavidromePage<NavidromeGenreDto> =
        getList("/api/genre", query, ListSerializer(NavidromeGenreDto.serializer()))

    // ---------------------------------------------------------------- players

    /** `GET /api/player`. */
    suspend fun getPlayers(query: RestQuery = RestQuery()): NavidromePage<NavidromePlayerDto> =
        getList("/api/player", query, ListSerializer(NavidromePlayerDto.serializer()))

    /** `GET /api/player/{id}`. */
    suspend fun getPlayer(id: String): NavidromePlayerDto =
        getOne("/api/player", id, NavidromePlayerDto.serializer())

    /** `POST /api/player`. */
    suspend fun createPlayer(player: NavidromePlayerDto): NavidromeMutationDto =
        postForMutation("/api/player", ndJson.encodeToString(NavidromePlayerDto.serializer(), player))

    /** `PUT /api/player/{id}`. */
    suspend fun updatePlayer(id: String, player: NavidromePlayerDto): NavidromePlayerDto =
        putJson("/api/player", id, ndJson.encodeToString(NavidromePlayerDto.serializer(), player), NavidromePlayerDto.serializer())

    /** `DELETE /api/player/{id}`. */
    suspend fun deletePlayer(id: String): NavidromeMutationDto =
        deleteForMutation("/api/player", id)

    // ------------------------------------------------------------ transcodings

    /** `GET /api/transcoding` (only when `EnableTranscodingConfig` is on). */
    suspend fun getTranscodings(query: RestQuery = RestQuery()): NavidromePage<NavidromeTranscodingDto> =
        getList("/api/transcoding", query, ListSerializer(NavidromeTranscodingDto.serializer()))

    /** `GET /api/transcoding/{id}`. */
    suspend fun getTranscoding(id: String): NavidromeTranscodingDto =
        getOne("/api/transcoding", id, NavidromeTranscodingDto.serializer())

    /** `POST /api/transcoding`. */
    suspend fun createTranscoding(transcoding: NavidromeTranscodingDto): NavidromeMutationDto =
        postForMutation("/api/transcoding", ndJson.encodeToString(NavidromeTranscodingDto.serializer(), transcoding))

    /** `PUT /api/transcoding/{id}`. */
    suspend fun updateTranscoding(id: String, transcoding: NavidromeTranscodingDto): NavidromeTranscodingDto =
        putJson("/api/transcoding", id, ndJson.encodeToString(NavidromeTranscodingDto.serializer(), transcoding), NavidromeTranscodingDto.serializer())

    /** `DELETE /api/transcoding/{id}`. */
    suspend fun deleteTranscoding(id: String): NavidromeMutationDto =
        deleteForMutation("/api/transcoding", id)

    // ------------------------------------------------------------------ radios

    /** `GET /api/radio`. */
    suspend fun getRadios(query: RestQuery = RestQuery()): NavidromePage<NavidromeRadioDto> =
        getList("/api/radio", query, ListSerializer(NavidromeRadioDto.serializer()))

    /** `GET /api/radio/{id}`. */
    suspend fun getRadio(id: String): NavidromeRadioDto =
        getOne("/api/radio", id, NavidromeRadioDto.serializer())

    /** `POST /api/radio`. */
    suspend fun createRadio(radio: NavidromeRadioDto): NavidromeMutationDto =
        postForMutation("/api/radio", ndJson.encodeToString(NavidromeRadioDto.serializer(), radio))

    /** `PUT /api/radio/{id}`. */
    suspend fun updateRadio(id: String, radio: NavidromeRadioDto): NavidromeRadioDto =
        putJson("/api/radio", id, ndJson.encodeToString(NavidromeRadioDto.serializer(), radio), NavidromeRadioDto.serializer())

    /** `DELETE /api/radio/{id}`. */
    suspend fun deleteRadio(id: String): NavidromeMutationDto =
        deleteForMutation("/api/radio", id)

    /** `POST /api/radio/{id}/image`. */
    suspend fun uploadRadioImage(id: String, bytes: ByteArray, filename: String): NavidromeMutationDto =
        uploadImage("/api/radio/$id/image", bytes, filename)

    /** `DELETE /api/radio/{id}/image`. */
    suspend fun deleteRadioImage(id: String): NavidromeMutationDto =
        deleteForMutation("/api/radio/$id/image", null)

    // -------------------------------------------------------------------- tags

    /** `GET /api/tag`. */
    suspend fun getTags(query: RestQuery = RestQuery()): NavidromePage<NavidromeTagDto> =
        getList("/api/tag", query, ListSerializer(NavidromeTagDto.serializer()))

    /** `GET /api/tag/{id}`. */
    suspend fun getTag(id: String): NavidromeTagDto =
        getOne("/api/tag", id, NavidromeTagDto.serializer())

    /** `POST /api/tag`. */
    suspend fun createTag(tag: NavidromeTagDto): NavidromeMutationDto =
        postForMutation("/api/tag", ndJson.encodeToString(NavidromeTagDto.serializer(), tag))

    /** `PUT /api/tag/{id}`. */
    suspend fun updateTag(id: String, tag: NavidromeTagDto): NavidromeTagDto =
        putJson("/api/tag", id, ndJson.encodeToString(NavidromeTagDto.serializer(), tag), NavidromeTagDto.serializer())

    /** `DELETE /api/tag/{id}`. */
    suspend fun deleteTag(id: String): NavidromeMutationDto =
        deleteForMutation("/api/tag", id)

    // ------------------------------------------------------------------ shares

    /** `GET /api/share` (only when `EnableSharing` is on). */
    suspend fun getShares(query: RestQuery = RestQuery()): NavidromePage<NavidromeShareDto> =
        getList("/api/share", query, ListSerializer(NavidromeShareDto.serializer()))

    /** `GET /api/share/{id}`. */
    suspend fun getShare(id: String): NavidromeShareDto =
        getOne("/api/share", id, NavidromeShareDto.serializer())

    /** `POST /api/share`. */
    suspend fun createShare(share: NavidromeShareDto): NavidromeMutationDto =
        postForMutation("/api/share", ndJson.encodeToString(NavidromeShareDto.serializer(), share))

    /** `PUT /api/share/{id}`. */
    suspend fun updateShare(id: String, share: NavidromeShareDto): NavidromeShareDto =
        putJson("/api/share", id, ndJson.encodeToString(NavidromeShareDto.serializer(), share), NavidromeShareDto.serializer())

    /** `DELETE /api/share/{id}`. */
    suspend fun deleteShare(id: String): NavidromeMutationDto =
        deleteForMutation("/api/share", id)

    // --------------------------------------------------------------- playlists

    /** `GET /api/playlist`. */
    suspend fun getPlaylists(query: RestQuery = RestQuery()): NavidromePage<NavidromePlaylistDto> =
        getList("/api/playlist", query, ListSerializer(NavidromePlaylistDto.serializer()))

    /** `GET /api/playlist/{id}`. */
    suspend fun getPlaylist(id: String): NavidromePlaylistDto =
        getOne("/api/playlist", id, NavidromePlaylistDto.serializer())

    /** `POST /api/playlist` (JSON body). */
    suspend fun createPlaylist(playlist: NavidromePlaylistDto): NavidromeMutationDto =
        postForMutation("/api/playlist", ndJson.encodeToString(NavidromePlaylistDto.serializer(), playlist))

    /** `PUT /api/playlist/{id}`. */
    suspend fun updatePlaylist(id: String, playlist: NavidromePlaylistDto): NavidromePlaylistDto =
        putJson("/api/playlist", id, ndJson.encodeToString(NavidromePlaylistDto.serializer(), playlist), NavidromePlaylistDto.serializer())

    /** `DELETE /api/playlist/{id}`. */
    suspend fun deletePlaylist(id: String): NavidromeMutationDto =
        deleteForMutation("/api/playlist", id)

    /** `POST /api/playlist` with an M3U body (non-JSON content type). Returns the created M3U. */
    suspend fun importPlaylist(m3u: String): String =
        withContext(Dispatchers.IO) {
            val body = m3u.toRequestBody("text/plain".toMediaType())
            execute(Request.Builder().url("$baseUrl/api/playlist").post(body).build())
                .use { it.body?.string().orEmpty() }
        }

    /** `POST /api/playlist/{id}/image`. */
    suspend fun uploadPlaylistImage(id: String, bytes: ByteArray, filename: String): NavidromeMutationDto =
        uploadImage("/api/playlist/$id/image", bytes, filename)

    /** `DELETE /api/playlist/{id}/image`. */
    suspend fun deletePlaylistImage(id: String): NavidromeMutationDto =
        deleteForMutation("/api/playlist/$id/image", null)

    /**
     * `GET /api/playlist/{playlistId}/tracks`. Each row is a MediaFile with the
     * playlist columns (`id`, `mediaFileId`, `playlistId`) merged in.
     */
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

    /** `GET /api/playlist/{playlistId}/tracks/{id}`. */
    suspend fun getPlaylistTrack(playlistId: String, trackId: String): NavidromePlaylistTrackDto =
        withContext(Dispatchers.IO) {
            execute(Request.Builder().url("$baseUrl/api/playlist/$playlistId/tracks/$trackId").get().build())
                .use { decodeJsonObject(it.body?.string().orEmpty()).toPlaylistTrack() }
        }

    /**
     * `POST /api/playlist/{playlistId}/tracks`. Any combination of songs,
     * albums, artists and discs may be supplied; returns the number added.
     */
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

    /** `DELETE /api/playlist/{playlistId}/tracks?id=...` (one or many). */
    suspend fun removeFromPlaylist(playlistId: String, ids: List<String>): NavidromeMutationDto =
        deleteForMutation("/api/playlist/$playlistId/tracks", null, ids.map { "id" to it })

    /** `DELETE /api/playlist/{playlistId}/tracks/{id}`. */
    suspend fun removePlaylistTrack(playlistId: String, trackId: String): NavidromeMutationDto =
        deleteForMutation("/api/playlist/$playlistId/tracks/$trackId", null)

    /** `PUT /api/playlist/{playlistId}/tracks/{id}` with `insert_before`. */
    suspend fun reorderPlaylistTrack(
        playlistId: String,
        trackId: String,
        insertBefore: Int,
    ): NavidromeMutationDto = postForMutation(
        "/api/playlist/$playlistId/tracks/$trackId",
        ndJson.encodeToString(ReorderPayload.serializer(), ReorderPayload(insertBefore.toString())),
        method = "PUT",
    )

    /** `GET /api/song/{id}/playlists` — playlists containing the song. */
    suspend fun getSongPlaylists(songId: String): List<NavidromePlaylistDto> =
        getList("/api/song/$songId/playlists", RestQuery(), ListSerializer(NavidromePlaylistDto.serializer())).items

    // ------------------------------------------------------------------- queue

    /** `GET /api/queue` — the current user's play queue. */
    suspend fun getQueue(): NavidromePlayQueueDto =
        getOne("/api/queue", null, NavidromePlayQueueDto.serializer())

    /** `POST /api/queue` — replace the queue. */
    suspend fun saveQueue(ids: List<String>, current: Int, position: Long): Unit =
        sendNoContent("POST", "/api/queue", QueuePayload(ids, current, position))

    /** `PUT /api/queue` — partial update; omit a field to leave it unchanged. */
    suspend fun updateQueue(ids: List<String>? = null, current: Int? = null, position: Long? = null): Unit =
        sendNoContent("PUT", "/api/queue", QueuePayload(ids, current, position))

    /** `DELETE /api/queue`. */
    suspend fun clearQueue(): Unit =
        sendNoContent("DELETE", "/api/queue", null)

    // ----------------------------------------------------------------- missing

    /** `GET /api/missing` — songs flagged as missing (`missing=true`). */
    suspend fun getMissingFiles(query: RestQuery = RestQuery()): NavidromePage<NavidromeSongDto> =
        getList("/api/missing", query, ListSerializer(NavidromeSongDto.serializer()))

    /** `GET /api/missing/{id}`. */
    suspend fun getMissingFile(id: String): NavidromeSongDto =
        getOne("/api/missing", id, NavidromeSongDto.serializer())

    /** `DELETE /api/missing?id=...` — delete one or more missing entries. */
    suspend fun deleteMissingFiles(ids: List<String>): NavidromeMutationDto =
        deleteForMutation("/api/missing", null, ids.map { "id" to it })

    /** `DELETE /api/missing` (no ids) — delete every missing entry. */
    suspend fun deleteAllMissingFiles(): NavidromeMutationDto =
        deleteForMutation("/api/missing", null)

    // --------------------------------------------------------------- keepalive

    /** `GET /api/keepalive/`. */
    suspend fun keepAlive(): NavidromeKeepAliveDto =
        getOne("/api/keepalive/", null, NavidromeKeepAliveDto.serializer())

    /** `GET /api/insights/`. */
    suspend fun getInsights(): NavidromeInsightsDto =
        getOne("/api/insights/", null, NavidromeInsightsDto.serializer())

    // ------------------------------------------------------------- admin: misc

    /** `GET /api/inspect?id=...` (admin, `Inspect.Enabled`). */
    suspend fun inspect(id: String): NavidromeInspectDto =
        getOne("/api/inspect", null, NavidromeInspectDto.serializer(), listOf("id" to id))

    /** `GET /api/config/{path}` (admin, `DevUIShowConfig`). */
    suspend fun getConfig(path: String = ""): NavidromeConfigDto =
        getOne("/api/config/${path.trimStart('/')}", null, NavidromeConfigDto.serializer())

    // ------------------------------------------------------------- admin: users

    /** `GET /api/user` (admin). */
    suspend fun getUsers(query: RestQuery = RestQuery()): NavidromePage<NavidromeUserDto> =
        getList("/api/user", query, ListSerializer(NavidromeUserDto.serializer()))

    /** `GET /api/user/{id}` (admin). */
    suspend fun getUser(id: String): NavidromeUserDto =
        getOne("/api/user", id, NavidromeUserDto.serializer())

    /** `POST /api/user` (admin). */
    suspend fun createUser(user: NavidromeUserDto): NavidromeMutationDto =
        postForMutation("/api/user", ndJson.encodeToString(NavidromeUserDto.serializer(), user))

    /** `PUT /api/user/{id}` (admin). */
    suspend fun updateUser(id: String, user: NavidromeUserDto): NavidromeUserDto =
        putJson("/api/user", id, ndJson.encodeToString(NavidromeUserDto.serializer(), user), NavidromeUserDto.serializer())

    /** `DELETE /api/user/{id}` (admin). */
    suspend fun deleteUser(id: String): NavidromeMutationDto =
        deleteForMutation("/api/user", id)

    /** `GET /api/user/{id}/library` (admin). */
    suspend fun getUserLibraries(userId: String): List<NavidromeLibraryDto> =
        getList("/api/user/$userId/library", RestQuery(), ListSerializer(NavidromeLibraryDto.serializer())).items

    /** `PUT /api/user/{id}/library` (admin) — replaces the user's library access. */
    suspend fun setUserLibraries(userId: String, libraryIds: List<Int>): List<NavidromeLibraryDto> =
        withContext(Dispatchers.IO) {
            val body = ndJson.encodeToString(SetUserLibrariesPayload.serializer(), SetUserLibrariesPayload(libraryIds)).jsonBody()
            execute(Request.Builder().url("$baseUrl/api/user/$userId/library").put(body).build()).use { resp ->
                ndJson.decodeFromString(ListSerializer(NavidromeLibraryDto.serializer()), resp.body?.string().orEmpty())
            }
        }

    // ------------------------------------------------------------ admin: libraries

    /** `GET /api/library` (admin). */
    suspend fun getLibraries(query: RestQuery = RestQuery()): NavidromePage<NavidromeLibraryDto> =
        getList("/api/library", query, ListSerializer(NavidromeLibraryDto.serializer()))

    /** `GET /api/library/{id}` (admin). */
    suspend fun getLibrary(id: Int): NavidromeLibraryDto =
        getOne("/api/library", id.toString(), NavidromeLibraryDto.serializer())

    /** `POST /api/library` (admin). */
    suspend fun createLibrary(library: NavidromeLibraryDto): NavidromeMutationDto =
        postForMutation("/api/library", ndJson.encodeToString(NavidromeLibraryDto.serializer(), library))

    /** `PUT /api/library/{id}` (admin). */
    suspend fun updateLibrary(id: Int, library: NavidromeLibraryDto): NavidromeLibraryDto =
        putJson("/api/library", id.toString(), ndJson.encodeToString(NavidromeLibraryDto.serializer(), library), NavidromeLibraryDto.serializer())

    /** `DELETE /api/library/{id}` (admin). */
    suspend fun deleteLibrary(id: Int): NavidromeMutationDto =
        deleteForMutation("/api/library", id.toString())

    // -------------------------------------------------------------- admin: plugins

    /** `GET /api/plugin` (admin). */
    suspend fun getPlugins(query: RestQuery = RestQuery()): NavidromePage<NavidromePluginDto> =
        getList("/api/plugin", query, ListSerializer(NavidromePluginDto.serializer()))

    /** `GET /api/plugin/{id}` (admin). */
    suspend fun getPlugin(id: String): NavidromePluginDto =
        getOne("/api/plugin", id, NavidromePluginDto.serializer())

    /** `PUT /api/plugin/{id}` (admin). */
    suspend fun updatePlugin(id: String, update: NavidromePluginUpdateDto): NavidromePluginDto =
        putJson("/api/plugin", id, ndJson.encodeToString(NavidromePluginUpdateDto.serializer(), update), NavidromePluginDto.serializer())

    /** `POST /api/plugin/rescan` (admin). */
    suspend fun rescanPlugins(): NavidromeMutationDto =
        postForMutation("/api/plugin/rescan", "{}")

    // ------------------------------------------------------------------ events

    /**
     * `GET /api/events` (SSE, only mounted when `DevActivityPanel` is enabled).
     * Emits raw `data:` payloads as they arrive; the flow closes when the caller
     * cancels it.
     */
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

    // ------------------------------------------------------------ HTTP plumbing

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

    /** Blocking variant used from the OkHttp callback thread of [events]. */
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
