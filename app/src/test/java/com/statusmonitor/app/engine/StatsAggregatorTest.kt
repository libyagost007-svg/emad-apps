package com.statusmonitor.app.engine

import com.statusmonitor.app.core.engine.SessionEngine
import com.statusmonitor.app.core.engine.StatsAggregator
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.core.model.StatsPeriod
import com.statusmonitor.app.core.model.StatusEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class StatsAggregatorTest {

    private val zone = ZoneId.of("UTC")
    private val agg = StatsAggregator(zone)

    private fun ev(status: ServiceStatus, t: Long) = StatusEvent(serviceId = 1L, status = status, timestampMillis = t)

    @Test
    fun summarizeComputesUptimeDowntimeAndRatio() {
        // 0..3h online, 3h..4h offline, 4h..6h online (open)
        val h = 3_600_000L
        val events = listOf(
            ev(ServiceStatus.ONLINE, 0),
            ev(ServiceStatus.OFFLINE, 3 * h),
            ev(ServiceStatus.ONLINE, 4 * h),
        )
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 6 * h)
        val stats = agg.summarize(sessions, 0, 6 * h)

        assertEquals(5 * h, stats.uptimeMillis)
        assertEquals(1 * h, stats.downtimeMillis)
        assertEquals(1, stats.outageCount)
        assertEquals(2, stats.onlineSessionCount)
        assertEquals(3 * h, stats.longestOnlineSessionMillis)
        assertTrue(kotlin.math.abs(stats.uptimeRatio - (5.0 / 6.0)) < 1e-9)
    }

    @Test
    fun bucketizeDailySplitsAcrossDayBoundary() {
        val day = 24 * 3_600_000L
        // Online continuously across 3 days.
        val events = listOf(ev(ServiceStatus.ONLINE, 0))
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 3 * day)
        val buckets = agg.bucketize(sessions, 0, 3 * day, StatsPeriod.DAILY)

        assertEquals(3, buckets.size)
        buckets.forEach { assertEquals(day, it.uptimeMillis) }
    }

    @Test
    fun outageStartingBeforeWindowIsNotCountedButItsOverlapIsDowntime() {
        val h = 3_600_000L
        // OFFLINE begins 1h BEFORE the window; comes back ONLINE at +1h; a NEW
        // outage starts at +3h. Window is [0, 6h].
        val events = listOf(
            ev(ServiceStatus.OFFLINE, -1 * h),
            ev(ServiceStatus.ONLINE, 1 * h),
            ev(ServiceStatus.OFFLINE, 3 * h),
            ev(ServiceStatus.ONLINE, 4 * h),
        )
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 6 * h)
        val stats = agg.summarize(sessions, 0, 6 * h)

        // Only the outage that STARTED inside the window counts.
        assertEquals(1, stats.outageCount)
        // The pre-window outage still contributes its in-window overlap (0..1h).
        assertEquals(2 * h, stats.downtimeMillis) // 1h (overlap) + 1h (3h..4h)
        assertEquals(4 * h, stats.uptimeMillis)   // 1h..3h + 4h..6h
        // Online sessions that STARTED in the window: 1h..3h and 4h..6h => 2.
        assertEquals(2, stats.onlineSessionCount)
    }

    @Test
    fun emptySessionsYieldZeroStats() {
        val stats = agg.summarize(emptyList(), 0, 1000)
        assertEquals(0L, stats.uptimeMillis)
        assertEquals(0.0, stats.uptimeRatio, 1e-9)
    }
}
