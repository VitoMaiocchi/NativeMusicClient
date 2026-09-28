package ch.vitomaiocchi.navidromeclient.interfaces.types.opaque

import ch.vitomaiocchi.navidromeclient.interfaces.types.base.Track
import kotlinx.coroutines.flow.Flow

interface TrackListItem {
    suspend fun fetch(): Flow<Track?>
}
