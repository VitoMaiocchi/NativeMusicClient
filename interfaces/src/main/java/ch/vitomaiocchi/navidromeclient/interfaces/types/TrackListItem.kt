package ch.vitomaiocchi.navidromeclient.interfaces.types

import kotlinx.coroutines.flow.Flow

interface TrackListItem {
    fun fetch(): Flow<Track?>
}