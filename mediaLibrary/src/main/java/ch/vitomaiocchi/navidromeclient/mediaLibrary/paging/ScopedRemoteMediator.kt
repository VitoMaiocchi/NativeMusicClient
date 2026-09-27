package ch.vitomaiocchi.navidromeclient.mediaLibrary.paging
import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.paging.RemoteMediator.InitializeAction

/**
 * One mediator for every paged collection.
 *
 * The cached rows are read first (the repository fires the scope's network
 * refresh on flow start); this only owns paging: it appends the next slice and
 * reports when the server-side collection is exhausted.
 */
@OptIn(ExperimentalPagingApi::class)
internal class ScopedRemoteMediator<T : Any>(
    private val collection: PagedCollection<T>,
) : RemoteMediator<Int, T>() {

    override suspend fun initialize(): InitializeAction = InitializeAction.SKIP_INITIAL_REFRESH

    override suspend fun load(loadType: LoadType, state: PagingState<Int, T>): MediatorResult =
        try {
            when (loadType) {
                LoadType.REFRESH -> {
                    collection.refresh()
                    MediatorResult.Success(endOfPaginationReached = false)
                }
                LoadType.PREPEND -> MediatorResult.Success(endOfPaginationReached = true)
                LoadType.APPEND -> MediatorResult.Success(endOfPaginationReached = collection.append())
            }
        } catch (e: Exception) {
            MediatorResult.Error(e)
        }
}
