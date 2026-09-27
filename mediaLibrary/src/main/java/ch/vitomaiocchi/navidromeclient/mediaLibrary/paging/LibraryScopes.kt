package ch.vitomaiocchi.navidromeclient.mediaLibrary.paging
import androidx.paging.PagingSource
import androidx.room.withTransaction
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.SortType
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.BackendAPI
import ch.vitomaiocchi.navidromeclient.mediaLibrary.backend.Page
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.AlbumEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.AlbumListEntryEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.ArtistEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.ArtistListEntryEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.MusicDatabase
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.RemoteKeyEntity
import ch.vitomaiocchi.navidromeclient.mediaLibrary.local.toEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val PAGE_SIZE = 50

/**
 * A Room-backed, server-sorted collection. [key] identifies the scope so the
 * same result set can be re-read without re-hitting the network.
 */
internal interface PagedCollection<T : Any> {
    val key: String
    fun pagingSource(): PagingSource<Int, T>

    /** Re-reads offset 0 and replaces the cached membership. Errors propagate. */
    suspend fun refresh()

    /** Reads the next page; returns true when the collection is exhausted. */
    suspend fun append(): Boolean
}

internal class AlbumListScope(
    private val backend: BackendAPI,
    private val db: MusicDatabase,
    private val sortType: SortType,
    private val sortOrder: SortOrder,
) : PagedCollection<AlbumEntity> {

    override val key: String = "albums:$sortType:$sortOrder"
    private val mutex = Mutex()

    override fun pagingSource(): PagingSource<Int, AlbumEntity> = db.albumDao().paging(key)

    override suspend fun refresh() = mutex.withLock {
        val page = backend.albumsPage(sortType, sortOrder, 0, PAGE_SIZE)
        db.withTransaction {
            if (page.items.isNotEmpty()) db.albumDao().upsert(page.items.map { it.toEntity() })
            db.albumListDao().deleteFrom(key, page.items.size)
            db.albumListDao().upsert(page.items.mapIndexed { i, a ->
                AlbumListEntryEntity(key, i, a.id)
            })
            val total = page.total ?: page.items.size
            db.remoteKeyDao().upsert(
                RemoteKeyEntity(key, page.items.size, page.items.size < PAGE_SIZE || page.items.size >= total),
            )
        }
    }

    override suspend fun append(): Boolean = mutex.withLock {
        val remote = db.remoteKeyDao().get(key) ?: return@withLock true
        if (remote.endReached) return@withLock true
        val page = backend.albumsPage(sortType, sortOrder, remote.nextOffset, PAGE_SIZE)
        db.withTransaction {
            if (page.items.isNotEmpty()) db.albumDao().upsert(page.items.map { it.toEntity() })
            db.albumListDao().upsert(page.items.mapIndexed { i, a ->
                AlbumListEntryEntity(key, remote.nextOffset + i, a.id)
            })
        }
        val next = remote.nextOffset + page.items.size
        val end = page.items.isEmpty() || page.items.size < PAGE_SIZE ||
                (page.total != null && next >= page.total)
        db.remoteKeyDao().upsert(RemoteKeyEntity(key, next, end))
        end
    }
}

internal class ArtistListScope(
    private val backend: BackendAPI,
    private val db: MusicDatabase,
    private val sortType: SortType,
    private val sortOrder: SortOrder,
) : PagedCollection<ArtistEntity> {

    override val key: String = "artists:$sortType:$sortOrder"
    private val mutex = Mutex()

    override fun pagingSource(): PagingSource<Int, ArtistEntity> = db.artistDao().paging(key)

    override suspend fun refresh() = mutex.withLock {
        val page: Page<Artist> = backend.artistsPage(sortType, sortOrder, 0, PAGE_SIZE)
        db.withTransaction {
            if (page.items.isNotEmpty()) db.artistDao().upsert(page.items.map { it.toEntity() })
            db.artistListDao().deleteFrom(key, page.items.size)
            db.artistListDao().upsert(page.items.mapIndexed { i, a ->
                ArtistListEntryEntity(key, i, a.id)
            })
            val total = page.total ?: page.items.size
            db.remoteKeyDao().upsert(
                RemoteKeyEntity(key, page.items.size, page.items.size < PAGE_SIZE || page.items.size >= total),
            )
        }
    }

    override suspend fun append(): Boolean = mutex.withLock {
        val remote = db.remoteKeyDao().get(key) ?: return@withLock true
        if (remote.endReached) return@withLock true
        val page = backend.artistsPage(sortType, sortOrder, remote.nextOffset, PAGE_SIZE)
        db.withTransaction {
            if (page.items.isNotEmpty()) db.artistDao().upsert(page.items.map { it.toEntity() })
            db.artistListDao().upsert(page.items.mapIndexed { i, a ->
                ArtistListEntryEntity(key, remote.nextOffset + i, a.id)
            })
        }
        val next = remote.nextOffset + page.items.size
        val end = page.items.isEmpty() || page.items.size < PAGE_SIZE ||
                (page.total != null && next >= page.total)
        db.remoteKeyDao().upsert(RemoteKeyEntity(key, next, end))
        end
    }
}
