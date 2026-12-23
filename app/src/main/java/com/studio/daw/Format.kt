package com.studio.daw

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun formatDuration(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.US, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L)
}

internal fun formatTimer(ms: Long): String {
    val totalTenths = ms.coerceAtLeast(0L) / 100L
    return String.format(
        Locale.US,
        "%d:%02d.%d",
        totalTenths / 600L,
        (totalTenths / 10L) % 60L,
        totalTenths % 10L,
    )
}

private val editedAtFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.getDefault())

internal fun formatEditedAt(epochMs: Long): String =
    editedAtFormat.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
