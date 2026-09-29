package ch.vitomaiocchi.navidromeclient.mediaLibrary.network.navidrome

import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Shared Json instance for every Navidrome payload.
 *
 * `encodeDefaults = false` / `explicitNulls = false` matter for PUT/POST: the
 * REST layer treats the keys present in the body as the fields to update, so a
 * DTO serialised with defaults omitted becomes a partial update for free.
 */
internal val ndJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = false
    explicitNulls = false
}

/** `_order` values. */
enum class SortOrder(val wire: String) {
    ASC("ASC"),
    DESC("DESC"),
}

/** Values accepted by Navidrome's `_sort` query parameter for `GET /api/song`. */
enum class SongSort(val wire: String) {
    PLAY_DATE("playDate"),
    RECENTLY_ADDED("recently_added"),
    RATING("rating"),
    PLAY_COUNT("playCount"),
    STARRED("starred"),
    TITLE("title"),
    ARTIST("artist"),
    ALBUM_ARTIST("albumArtist"),
    ALBUM("album"),
    DURATION("duration"),
    YEAR("year"),
    GENRE("genre"),
    CHANNELS("channels"),
    BPM("bpm"),
    PATH("path"),
    COMMENT("comment"),
    CREATED_AT("createdAt"),
    RATED_AT("ratedAt"),
    STARRED_AT("starredAt"),
    RANDOM("random"),
}

/** Values accepted by `GET /api/album` `_sort`. */
enum class AlbumSort(val wire: String) {
    RECENTLY_ADDED("recently_added"),
    PLAY_DATE("playDate"),
    AVERAGE_RATING("averageRating"),
    PLAY_COUNT("playCount"),
    STARRED("starred"),
    NAME("name"),
    ARTIST("artist"),
    ALBUM_ARTIST("albumArtist"),
    MAX_YEAR("maxYear"),
    RATED_AT("ratedAt"),
    STARRED_AT("starredAt"),
    RANDOM("random"),
}

/** Values accepted by `GET /api/artist` `_sort`. */
enum class ArtistSort(val wire: String) {
    RECENTLY_ADDED("recently_added"),
    PLAY_DATE("playDate"),
    PLAY_COUNT("playCount"),
    STARRED("starred"),
    NAME("name"),
    SONG_COUNT("songCount"),
    ALBUM_COUNT("albumCount"),
    SIZE("size"),
    RATED_AT("ratedAt"),
    STARRED_AT("starredAt"),
    RANDOM("random"),
}

/**
 * Query options understood by every Navidrome REST collection.
 *
 * The server's grammar (`deluan/rest`):
 * - `_start` / `_end`  offset pagination, `_end` is exclusive;
 * - `_sort` / `_order` field + `ASC|DESC`;
 * - any non-underscore parameter is a filter; a repeated parameter is an `IN`
 *   list. Fields ending in `id` match exactly, everything else is a
 *   case-insensitive `LIKE 'value%'`.
 */
data class RestQuery(
    val offset: Int? = null,
    val size: Int? = null,
    val sort: String? = null,
    val order: SortOrder? = null,
    val filters: Map<String, Any?> = emptyMap(),
) {
    /** Appends this query to [base] (`base` must already be an absolute URL). */
    fun toUrl(base: String): String {
        val builder = base.toHttpUrl().newBuilder()
        offset?.let { builder.addQueryParameter("_start", it.toString()) }
        size?.let { builder.addQueryParameter("_end", ((offset ?: 0) + it).toString()) }
        sort?.let { builder.addQueryParameter("_sort", it) }
        order?.let { builder.addQueryParameter("_order", it.wire) }
        filters.forEach { (key, value) ->
            when (value) {
                null -> Unit
                is Iterable<*> -> value.filterNotNull().forEach { builder.addQueryParameter(key, it.toString()) }
                is Array<*> -> value.filterNotNull().forEach { builder.addQueryParameter(key, it.toString()) }
                else -> builder.addQueryParameter(key, value.toString())
            }
        }
        return builder.build().toString()
    }

    fun withSort(sort: SongSort, order: SortOrder? = this.order) = copy(sort = sort.wire, order = order)

    fun withSort(sort: AlbumSort, order: SortOrder? = this.order) = copy(sort = sort.wire, order = order)

    fun withSort(sort: ArtistSort, order: SortOrder? = this.order) = copy(sort = sort.wire, order = order)

    fun filter(vararg pairs: Pair<String, Any?>) = copy(filters = filters + pairs.toMap())

    companion object {
        fun page(offset: Int, size: Int): RestQuery = RestQuery(offset = offset, size = size)

        fun page(
            offset: Int,
            size: Int,
            sort: SongSort,
            order: SortOrder = SortOrder.DESC,
        ): RestQuery = RestQuery(offset = offset, size = size, sort = sort.wire, order = order)

        fun page(
            offset: Int,
            size: Int,
            sort: AlbumSort,
            order: SortOrder = SortOrder.DESC,
        ): RestQuery = RestQuery(offset = offset, size = size, sort = sort.wire, order = order)

        fun page(
            offset: Int,
            size: Int,
            sort: ArtistSort,
            order: SortOrder = SortOrder.DESC,
        ): RestQuery = RestQuery(offset = offset, size = size, sort = sort.wire, order = order)
    }
}

/** A page of a collection plus the server's `X-Total-Count`. */
data class NavidromePage<T>(val items: List<T>, val total: Int)
