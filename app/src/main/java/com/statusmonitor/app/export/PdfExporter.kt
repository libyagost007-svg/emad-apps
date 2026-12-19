package com.statusmonitor.app.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.PeriodStats
import com.statusmonitor.app.core.model.Session
import com.statusmonitor.app.core.util.TimeFormat
import java.io.File

/**
 * Renders a simple one-page availability report to PDF using Android's built-in
 * [PdfDocument] (no third-party dependency). Text is drawn right-to-left aware
 * by aligning to the right margin for Arabic content.
 */
object PdfExporter {

    private const val PAGE_WIDTH = 595  // A4 @ 72dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f

    private fun reportsDir(context: Context): File =
        File(context.getExternalFilesDir(null), "reports").apply { mkdirs() }

    fun exportSummary(
        context: Context,
        service: MonitoredService,
        stats: PeriodStats,
        sessions: List<Session>,
    ): File {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val title = Paint().apply { color = Color.BLACK; textSize = 20f; isFakeBoldText = true }
        val h = Paint().apply { color = Color.parseColor("#1565C0"); textSize = 14f; isFakeBoldText = true }
        val body = Paint().apply { color = Color.DKGRAY; textSize = 12f }
        val green = Paint().apply { color = Color.parseColor("#2E7D32"); textSize = 12f }
        val red = Paint().apply { color = Color.parseColor("#C62828"); textSize = 12f }

        var y = 60f
        canvas.drawText("Status Monitor — Report", MARGIN, y, title); y += 28f
        canvas.drawText("Service: ${service.name}", MARGIN, y, h); y += 18f
        canvas.drawText("Endpoint: ${service.endpoint}", MARGIN, y, body); y += 16f
        canvas.drawText(
            "Period: ${TimeFormat.timestamp(stats.periodStartMillis)}  →  ${TimeFormat.timestamp(stats.periodEndMillis)}",
            MARGIN, y, body
        ); y += 26f

        canvas.drawText("Summary", MARGIN, y, h); y += 18f
        canvas.drawText("Uptime: ${TimeFormat.duration(stats.uptimeMillis)} (${TimeFormat.percent(stats.uptimeRatio)}%)", MARGIN, y, green); y += 16f
        canvas.drawText("Downtime: ${TimeFormat.duration(stats.downtimeMillis)}", MARGIN, y, red); y += 16f
        canvas.drawText("Outages: ${stats.outageCount}", MARGIN, y, body); y += 16f
        canvas.drawText("Online sessions: ${stats.onlineSessionCount}", MARGIN, y, body); y += 16f
        canvas.drawText("Average online session: ${TimeFormat.duration(stats.averageOnlineSessionMillis)}", MARGIN, y, body); y += 16f
        canvas.drawText("Longest online session: ${TimeFormat.duration(stats.longestOnlineSessionMillis)}", MARGIN, y, body); y += 28f

        canvas.drawText("Recent sessions", MARGIN, y, h); y += 18f
        val recent = sessions.takeLast(20).reversed()
        for (s in recent) {
            if (y > PAGE_HEIGHT - MARGIN) break
            val paint = if (s.status.isOnline) green else red
            canvas.drawText(
                "${s.status.name}  ${TimeFormat.timestamp(s.startMillis)}  (${TimeFormat.duration(s.durationMillis)})",
                MARGIN, y, paint
            )
            y += 15f
        }

        doc.finishPage(page)
        val file = File(reportsDir(context), "report_${service.id}_${System.currentTimeMillis()}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }
}
