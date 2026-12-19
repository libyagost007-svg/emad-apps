package com.statusmonitor.app.export

import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.PeriodStats
import com.statusmonitor.app.core.model.Session
import com.statusmonitor.app.core.util.TimeFormat
import java.time.ZoneId

/**
 * Pure CSV construction — no Android, no file I/O — so it is unit-testable and
 * reusable. The Android wrapper ([CsvExporter]) just writes the returned string
 * to a file.
 */
object CsvBuilder {

    private fun esc(value: String): String =
        if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value

    /** A sessions report: one row per availability session. */
    fun sessionsCsv(
        service: MonitoredService,
        sessions: List<Session>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val sb = StringBuilder()
        sb.append("service,status,start,end,duration,open\n")
        for (s in sessions) {
            sb.append(esc(service.name)).append(',')
                .append(s.status.name).append(',')
                .append(esc(TimeFormat.timestamp(s.startMillis, zoneId))).append(',')
                .append(esc(TimeFormat.timestamp(s.endMillis, zoneId))).append(',')
                .append(esc(TimeFormat.duration(s.durationMillis))).append(',')
                .append(s.isOpen)
                .append('\n')
        }
        return sb.toString()
    }

    /** A one-row summary report for a period. */
    fun summaryCsv(
        service: MonitoredService,
        stats: PeriodStats,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val sb = StringBuilder()
        sb.append("service,period_start,period_end,uptime,downtime,uptime_percent,outages,avg_online,longest_online\n")
        sb.append(esc(service.name)).append(',')
            .append(esc(TimeFormat.timestamp(stats.periodStartMillis, zoneId))).append(',')
            .append(esc(TimeFormat.timestamp(stats.periodEndMillis, zoneId))).append(',')
            .append(esc(TimeFormat.duration(stats.uptimeMillis))).append(',')
            .append(esc(TimeFormat.duration(stats.downtimeMillis))).append(',')
            .append(TimeFormat.percent(stats.uptimeRatio)).append(',')
            .append(stats.outageCount).append(',')
            .append(esc(TimeFormat.duration(stats.averageOnlineSessionMillis))).append(',')
            .append(esc(TimeFormat.duration(stats.longestOnlineSessionMillis)))
            .append('\n')
        return sb.toString()
    }
}
