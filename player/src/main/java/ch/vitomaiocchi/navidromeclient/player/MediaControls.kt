package ch.vitomaiocchi.navidromeclient.player

/**
 * What a media control - the notification, the lock screen, a Bluetooth button -
 * asks the player to do. Implemented by [PlayerController], so those controls
 * drive the custom queue instead of the engine's one-item ExoPlayer playlist.
 *
 * The verbs are the transport only: everything else (what plays next, where the
 * queue points) stays the player's decision.
 */
interface MediaControls {

    fun onPlay()

    fun onPause()

    /** Moves within the current track, in milliseconds. */
    fun onSeekTo(positionMs: Long)

    fun onSeekToNext()

    fun onSeekToPrevious()
}
