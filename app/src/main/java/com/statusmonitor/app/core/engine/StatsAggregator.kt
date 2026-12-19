package com.statusmonitor.app.core.engine

import com.statusmonitor.app.core.model.PeriodStats
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.core.model.Session
import com.statusmonitor.app.core.model.StatsBucket
import com.statusmonitor.app.core.model.StatsPeriod
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Pure aggregation of [Session]s into summary [PeriodStats] and per-bucket
 * series ([StatsBucket]) for charts. Time-zone aware so that "daily" means the
 * user's local day, not a UTC day.
 */
class StatsAggregator(
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {

    /** Summary over the half-open window [windowStart, windowEnd). */
    fun summarize(
        sessions: List<Session>,
        windowStart: Long,
        windowEnd: Long,
    ): PeriodStats {
        val serviceId = sessions.firstOrNull()?.serviceId ?: 0L
        val clipped = sessions.mapNotNull { SessionEngine.clip(it, windowStart, windowEnd) }

        val uptime = SessionEngine.totalDurationOf(clipped, ServiceStatus.ONLINE)
        val downtime = SessionEngine.totalDurationOf(clipped, ServiceStatus.OFFLINE)

        // An outage is counted only when the OFFLINE *transition itself* happened
        // inside the window. An outage that began before windowStart contributes
        // its overlapping downtime (via `clipped`) but is NOT a new outage here.
        fun startedInWindow(startMillis: Long) = startMillis in windowStart until windowEnd
        val outages = sessions.count { it.status == ServiceStatus.OFFLINE && startedInWindow(it.startMillis) }

        // Online sessions that *began* in the window, measured by their clipped
        // duration, so counts and averages stay consistent with the outage rule.
        val onlineStarted = sessions.filter { it.status == ServiceStatus.ONLINE && startedInWindow(it.startMillis) }
        val onlineDurations = onlineStarted.mapNotNull { SessionEngine.clip(it, windowStart, windowEnd)?.durationMillis }
        val avgOnline = if (onlineDurations.isEmpty()) 0L else onlineDurations.sum() / onlineDurations.size
        val longestOnline = onlineDurations.maxOrNull() ?: 0L
        val onlineSessions = onlineStarted

        return PeriodStats(
            serviceId = serviceId,
            periodStartMillis = windowStart,
            periodEndMillis = windowEnd,
            uptimeMillis = uptime,
            downtimeMillis = downtime,
            outageCount = outages,
            onlineSessionCount = onlineSessions.size,
            averageOnlineSessionMillis = avgOnline,
            longestOnlineSessionMillis = longestOnline,
        )
    }

    /**
     * Build an ordered series of buckets covering [windowStart, windowEnd),
     * one per day / week / month, each holding clipped uptime & downtime.
     */
    fun bucketize(
        sessions: List<Session>,
        windowStart: Long,
        windowEnd: Long,
        period: StatsPeriod,
    ): List<StatsBucket> {
        val boundaries = boundaries(windowStart, windowEnd, period)
        val result = ArrayList<StatsBucket>(boundaries.size - 1)
        for (i in 0 until boundaries.size - 1) {
            val bStart = boundaries[i]
            val bEnd = boundaries[i + 1]
            val clipped = sessions.mapNotNull { SessionEngine.clip(it, bStart, bEnd) }
            result.add(
                StatsBucket(
                    labelMillis = bStart,
                    uptimeMillis = SessionEngine.totalDurationOf(clipped, ServiceStatus.ONLINE),
                    downtimeMillis = SessionEngine.totalDurationOf(clipped, ServiceStatus.OFFLINE),
                    // Same rule as summarize(): only outages that started in this bucket.
                    outageCount = sessions.count {
                        it.status == ServiceStatus.OFFLINE && it.startMillis >= bStart && it.startMillis < bEnd
                    },
                )
            )
        }
        return result
    }

    /** Local-time bucket edges as epoch millis, from windowStart to windowEnd inclusive. */
    private fun boundaries(windowStart: Long, windowEnd: Long, period: StatsPeriod): List<Long> {
        val startDate = LocalDate.ofInstant(Instant.ofEpochMilli(windowStart), zoneId)
        val endDate = LocalDate.ofInstant(Instant.ofEpochMilli(windowEnd), zoneId)
        val edges = ArrayList<Long>()

        var cursor = alignDown(startDate, period)
        while (!cursor.isAfter(endDate)) {
            val millis = cursor.atStartOfDay(zoneId).toInstant().toEpochMilli()
            edges.add(millis.coerceIn(windowStart, windowEnd))
            cursor = next(cursor, period)
        }
        // Ensure the window end closes the final bucket.
        if (edges.isEmpty() || edges.last() < windowEnd) edges.add(windowEnd)
        // De-duplicate while preserving order (coerce can collide at the edges).
        return edges.distinct()
    }

    private fun alignDown(date: LocalDate, period: StatsPeriod): LocalDate = when (period) {
        StatsPeriod.DAILY -> date
        StatsPeriod.WEEKLY -> {
            val field = WeekFields.of(Locale.getDefault()).dayOfWeek()
            date.with(field, 1L)
        }
        StatsPeriod.MONTHLY -> date.withDayOfMonth(1)
    }

    private fun next(date: LocalDate, period: StatsPeriod): LocalDate = when (period) {
        StatsPeriod.DAILY -> date.plusDays(1)
        StatsPeriod.WEEKLY -> date.plusWeeks(1)
        StatsPeriod.MONTHLY -> date.plusMonths(1)
    }

    companion object {
        /** Convenience: start-of-today in the given zone, as epoch millis. */
        fun startOfToday(zoneId: ZoneId = ZoneId.systemDefault()): Long =
            LocalDate.now(zoneId).atStartOfDay(zoneId).toInstant().toEpochMilli()

        fun daysAgo(days: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long =
            LocalDate.now(zoneId).minus(days, ChronoUnit.DAYS)
                .atStartOfDay(zoneId).toInstant().toEpochMilli()
    }
}
