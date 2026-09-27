package ch.vitomaiocchi.navidromeclient.interfaces.types

interface TrackListItem {
    /** Identity of this occurrence, not of the track: unique within the list and stable across emissions. */
    val id: String

    /** The track this row stands for, or null if it no longer exists. */
    suspend fun fetch(): Track?
}
