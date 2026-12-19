package com.statusmonitor.app.core.model

/**
 * Aggregated availability metrics over a time window, derived from sessions.
 */
data class PeriodStats(
    val serviceId: Long,
    val periodStartMillis: Long,
    val periodEndMillis: Long,
    val uptimeMillis: Long,
    val downtimeMillis: Long,
    val outageCount: Int,
    val onlineSessionCount: Int,
    val averageOnlineSessionMillis: Long,
    val longestOnlineSessionMillis: Long,
) {
    /** Uptime as a fraction [0..1] of the measured (online+offline) time. */
    val uptimeRatio: Double
        get() {
            val measured = uptimeMillis + downtimeMillis
            return if (measured <= 0L) 0.0 else uptimeMillis.toDouble() / measured
        }

    val uptimePercent: Double get() = uptimeRatio * 100.0
}

/** One bucket (e.g. a single day) used to build a bar/line chart. */
data class StatsBucket(
    val labelMillis: Long,
    val uptimeMillis: Long,
    val downtimeMillis: Long,
    val outageCount: Int,
) {
    val uptimeRatio: Double
        get() {
            val measured = uptimeMillis + downtimeMillis
            return if (measured <= 0L) 0.0 else uptimeMillis.toDouble() / measured
        }
}

enum class StatsPeriod { DAILY, WEEKLY, MONTHLY }
