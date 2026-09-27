package ch.vitomaiocchi.navidromeclient.interfaces.types

data class Queue (
    val current: Track,
    val activeQueue: List<Track>,
    val passiveQueue: List<TrackListItem>,
    val trackList: TrackList
)