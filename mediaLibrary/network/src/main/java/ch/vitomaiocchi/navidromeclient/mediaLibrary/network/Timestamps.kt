package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * Both protocols carry dates as RFC-3339-ish strings. The domain stores epoch
 * milliseconds so SQLite can sort them; a value that does not parse is treated
 * as absent rather than failing the whole page over one bad row.
 */
internal fun String?.toEpochMillis(): Long? {
    val text = this?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching { Instant.parse(text).toEpochMilli() }
        .recoverCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        .recoverCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }
        .getOrNull()
}
