package com.statusmonitor.app.engine

import com.statusmonitor.app.core.engine.CheckScheduler
import com.statusmonitor.app.core.model.MonitoredService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckSchedulerTest {

    @Test
    fun neverCheckedIsAlwaysDue() {
        assertTrue(CheckScheduler.isDue(lastCheckedMillis = null, intervalSeconds = 60, nowMillis = 1_000_000))
    }

    @Test
    fun notDueBeforeIntervalElapses() {
        // interval 60s, checked 30s ago -> not due
        assertFalse(CheckScheduler.isDue(lastCheckedMillis = 1_000_000, intervalSeconds = 60, nowMillis = 1_030_000))
    }

    @Test
    fun dueOnceIntervalElapses() {
        // interval 60s, checked 60s ago -> due
        assertTrue(CheckScheduler.isDue(lastCheckedMillis = 1_000_000, intervalSeconds = 60, nowMillis = 1_060_000))
    }

    @Test
    fun perServiceIntervalsAreIndependent() {
        val now = 1_000_000L
        val fast = MonitoredService(id = 1, name = "fast", endpoint = "a", checkIntervalSeconds = 30, lastCheckedMillis = now - 40_000)
        val slow = MonitoredService(id = 2, name = "slow", endpoint = "b", checkIntervalSeconds = 300, lastCheckedMillis = now - 40_000)
        val due = CheckScheduler.dueServices(listOf(fast, slow), now)
        assertEquals(listOf(1L), due.map { it.id }) // only the 30s service is due at +40s
    }

    @Test
    fun disabledServicesAreNeverDue() {
        val now = 1_000_000L
        val disabled = MonitoredService(id = 3, name = "off", endpoint = "c", checkIntervalSeconds = 10, enabled = false, lastCheckedMillis = null)
        assertTrue(CheckScheduler.dueServices(listOf(disabled), now).isEmpty())
    }
}
