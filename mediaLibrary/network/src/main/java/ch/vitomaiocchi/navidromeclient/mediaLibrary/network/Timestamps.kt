/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Helpers for parsing the RFC-3339-like timestamps carried by both protocols into epoch milliseconds.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

internal fun String?.toEpochMillis(): Long? {
    val text = this?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val instant = runCatching {
        if (text.endsWith('Z') || text.endsWith('z')) Instant.parse(text)
        else OffsetDateTime.parse(text).toInstant()
    }.recoverCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC) }.getOrNull()
    return instant?.toEpochMilli()
}
