package ch.vitomaiocchi.navidromeclient.ui.util

import kotlin.time.Duration

internal fun Duration.label(): String {
    val seconds = inWholeSeconds.coerceAtLeast(0)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val rest = seconds % 60
    return if (hours > 0) "$hours:${minutes.pad()}:${rest.pad()}" else "$minutes:${rest.pad()}"
}

private fun Long.pad(): String = toString().padStart(2, '0')
