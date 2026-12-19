package com.statusmonitor.app.core.engine

import com.statusmonitor.app.core.model.MonitoredService

/**
 * Pure scheduling logic: decides which services are *due* for a check based on
 * each service's own [MonitoredService.checkIntervalSeconds] and when it was
 * last checked. This replaces the previous one-interval-for-all behaviour.
 */
object CheckScheduler {

    fun isDue(lastCheckedMillis: Long?, intervalSeconds: Int, nowMillis: Long): Boolean {
        if (lastCheckedMillis == null) return true
        val intervalMillis = intervalSeconds.toLong() * 1000L
        return nowMillis - lastCheckedMillis >= intervalMillis
    }

    fun dueServices(services: List<MonitoredService>, nowMillis: Long): List<MonitoredService> =
        services.filter { it.enabled && isDue(it.lastCheckedMillis, it.checkIntervalSeconds, nowMillis) }

    /** Milliseconds until the earliest next check, for sleeping efficiently.
     *  Returns null when nothing is scheduled (no enabled services). */
    fun millisUntilNextDue(services: List<MonitoredService>, nowMillis: Long): Long? {
        val enabled = services.filter { it.enabled }
        if (enabled.isEmpty()) return null
        return enabled.minOf { s ->
            val last = s.lastCheckedMillis ?: return 0L
            val due = last + s.checkIntervalSeconds.toLong() * 1000L
            (due - nowMillis).coerceAtLeast(0L)
        }
    }
}
