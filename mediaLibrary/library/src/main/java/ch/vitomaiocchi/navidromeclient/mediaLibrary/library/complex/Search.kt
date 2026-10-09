package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SearchResult
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.EagerLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.complex.lazy.emptyLazyList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.cache.PAGE_SIZE
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.toApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Search is the one read that goes the other way round: the server is asked
 * first, and the cache answers only when that call fails. A query shorter than
 * [MIN_SEARCH_LENGTH] returns an empty list; results are capped at
 * [MAX_SEARCH_RESULTS]. Whatever the server returned is written into the cache,
 * so the same query can still be answered offline.
 */
internal class Search(
    private val remote: RemoteLibrary,
    private val local: LocalLibrary,
) {

    fun search(query: String): Flow<LazyList<SearchResult>> = flow {
        val trimmed = query.trim()
        if (trimmed.length < MIN_SEARCH_LENGTH) {
            emit(emptyLazyList())
            return@flow
        }
        val results = runCatching { searchRemote(trimmed) }.getOrElse { searchLocal(trimmed) }
        emit(EagerLazyList(results))
    }

    private suspend fun searchRemote(query: String): List<SearchResult> {
        val results = ArrayList<SearchResult>()
        var offset = 0
        // The cap is on the results handed back, not on the offsets asked for: one
        // page can carry a full page of tracks *and* of albums *and* of artists, so
        // a loop bounded only by offset could return several times the cap.
        while (results.size < MAX_SEARCH_RESULTS) {
            val page = remote.search(query, offset, PAGE_SIZE)
            results += page.tracks.map { SearchResult.TrackResult(it.toApi()) }
            results += page.albums.map { SearchResult.AlbumResult(it.toApi()) }
            results += page.artists.map { SearchResult.ArtistResult(it.toApi()) }
            // Whatever the server returned is worth keeping: the cache answers
            // this same query offline, out of whatever it happens to hold.
            local.updateTracks(page.tracks)
            local.updateAlbums(page.albums)
            local.updateArtists(page.artists)
            val exhausted = page.tracks.size < PAGE_SIZE &&
                page.albums.size < PAGE_SIZE &&
                page.artists.size < PAGE_SIZE
            if (exhausted) break
            offset += PAGE_SIZE
        }
        return results.take(MAX_SEARCH_RESULTS)
    }

    private suspend fun searchLocal(query: String): List<SearchResult> =
        local.search(query, 0, MAX_SEARCH_RESULTS).map { it.toApi() }

    private companion object {
        const val MIN_SEARCH_LENGTH = 2
        const val MAX_SEARCH_RESULTS = 500
    }
}
