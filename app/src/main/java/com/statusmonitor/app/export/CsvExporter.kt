package com.statusmonitor.app.export

import android.content.Context
import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.PeriodStats
import com.statusmonitor.app.core.model.Session
import java.io.File

/** Android wrapper: writes [CsvBuilder] output into the app's reports dir. */
object CsvExporter {

    private fun reportsDir(context: Context): File =
        File(context.getExternalFilesDir(null), "reports").apply { mkdirs() }

    fun exportSessions(
        context: Context,
        service: MonitoredService,
        sessions: List<Session>,
    ): File {
        val file = File(reportsDir(context), "sessions_${service.id}_${System.currentTimeMillis()}.csv")
        file.writeText(CsvBuilder.sessionsCsv(service, sessions))
        return file
    }

    fun exportSummary(
        context: Context,
        service: MonitoredService,
        stats: PeriodStats,
    ): File {
        val file = File(reportsDir(context), "summary_${service.id}_${System.currentTimeMillis()}.csv")
        file.writeText(CsvBuilder.summaryCsv(service, stats))
        return file
    }
}
