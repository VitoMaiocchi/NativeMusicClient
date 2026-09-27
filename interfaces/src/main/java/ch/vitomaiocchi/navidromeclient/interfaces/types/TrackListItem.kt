package ch.vitomaiocchi.navidromeclient.interfaces.types

import kotlinx.coroutines.flow.Flow

interface TrackListItem {
    suspend fun fetch(): Flow<Track?>
}
