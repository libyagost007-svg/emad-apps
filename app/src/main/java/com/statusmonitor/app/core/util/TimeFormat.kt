package com.statusmonitor.app.core.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure formatting helpers shared by the UI and the exporters. */
object TimeFormat {

    private val isoFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun timestamp(millis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        isoFormatter.withZone(zoneId).format(Instant.ofEpochMilli(millis))

    /** Human-readable duration, e.g. 90_061_000 -> "1d 1h 1m". */
    fun duration(millis: Long): String {
        if (millis <= 0L) return "0m"
        var remaining = millis / 1000 // seconds
        val days = remaining / 86_400; remaining %= 86_400
        val hours = remaining / 3_600; remaining %= 3_600
        val minutes = remaining / 60
        val seconds = remaining % 60

        val parts = ArrayList<String>()
        if (days > 0) parts.add("${days}d")
        if (hours > 0) parts.add("${hours}h")
        if (minutes > 0) parts.add("${minutes}m")
        if (parts.isEmpty()) parts.add("${seconds}s")
        return parts.joinToString(" ")
    }

    fun percent(ratio: Double): String =
        String.format(Locale.US, "%.2f", ratio * 100.0)
}
