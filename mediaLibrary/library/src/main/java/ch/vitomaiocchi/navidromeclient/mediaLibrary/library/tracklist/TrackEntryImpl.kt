package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.tracklist

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.LocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.base.LibTrack
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.paging.PAGE_SIZE
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/**
 * A list row. `observe()` is opaque to callers: it emits the cached track (if
 * any, null while nothing is loaded) and lazily pulls the page containing this
 * row when the cache does not have it.
 *
 * It is a read, so it never throws: if the page cannot be fetched the row simply
 * stays unresolved until a later refresh makes it reachable again.
 */
internal class TrackEntryImpl(
    private val position: Int,
    private val cachedTrackId: String?,
    private val source: TrackListSource,
    private val loader: TrackListLoader,
    private val local: LocalLibrary,
) : Entry<LibTrack> {

    // Once a row has been read it is known, so a later caller can be handed it
    // without another read: that is what [peek] promises.
    @Volatile
    private var cached: LibTrack? = null

    override fun peek(): LibTrack? = cached

    override fun observe(): Flow<LibTrack?> = flow {
        emit(load())
        if (cachedTrackId == null && cached == null) {
            loader.ensurePage(source, position / PAGE_SIZE)
            emit(load())
        }
    }.distinctUntilChanged()

    /** The row, read at most once; never fetches the page it lives on. */
    private suspend fun load(): LibTrack? = cached ?: read().also { cached = it }

    private suspend fun read(): LibTrack? {
        val id = cachedTrackId ?: local.trackIdAt(source.key, position) ?: return null
        return local.track(id)
    }
}
