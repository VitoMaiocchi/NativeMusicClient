package ch.vitomaiocchi.navidromeclient.interfaces.types.variants

import kotlin.time.Duration

data class Progress(
    val position: Duration, //position at measuredAt
    val duration: Duration,
    val measuredAt: Duration, //SystemClock.elapsedRealtime at measurement
    val playing: Boolean, //if true the position keeps advancing from measuredAt
)
