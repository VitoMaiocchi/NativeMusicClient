package ch.vitomaiocchi.navidromeclient.mediaLibrary.tracklist
import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.MusicDatabase
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toDomain
import ch.vitomaiocchi.navidromeclient.mediaLibrary.paging.PAGE_SIZE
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
    private val db: MusicDatabase,
) : Entry<Track> {

    // Once a row has been read it is known, so a later caller can be handed it
    // without another read: that is what [peek] promises.
    @Volatile
    private var cached: Track? = null

    override fun peek(): Track? = cached

    override fun observe(): Flow<Track?> = flow {
        emit(load())
        if (cachedTrackId == null && cached == null) {
            loader.ensurePage(source, position / PAGE_SIZE)
            emit(load())
        }
    }.distinctUntilChanged()

    /** The row, read at most once; never fetches the page it lives on. */
    private suspend fun load(): Track? = cached ?: read().also { cached = it }

    private suspend fun read(): Track? {
        val id = cachedTrackId
            ?: db.trackListDao().trackIdAt(source.key, position)
            ?: return null
        return db.trackDao().get(id)?.toDomain()
    }
}
