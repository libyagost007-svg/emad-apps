package com.statusmonitor.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.statusmonitor.app.core.model.StatsBucket
import com.statusmonitor.app.ui.theme.OfflineRed
import com.statusmonitor.app.ui.theme.OnlineGreen

/**
 * Stacked bar chart of uptime (green) vs downtime (red) per bucket. Pure Compose
 * Canvas — no chart library — so it builds with no extra dependency and renders
 * correctly in both themes and RTL layouts.
 */
@Composable
fun UptimeBarChart(
    buckets: List<StatsBucket>,
    modifier: Modifier = Modifier,
) {
    if (buckets.isEmpty()) {
        Text(
            text = "—",
            modifier = modifier.fillMaxWidth().padding(16.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    Column(modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            val n = buckets.size
            val slot = size.width / n
            val barWidth = slot * 0.6f
            val gap = (slot - barWidth) / 2f
            val maxMeasured = buckets.maxOf { (it.uptimeMillis + it.downtimeMillis).coerceAtLeast(1L) }.toFloat()

            buckets.forEachIndexed { i, b ->
                val x = i * slot + gap
                val total = (b.uptimeMillis + b.downtimeMillis).toFloat()
                val totalH = (total / maxMeasured) * size.height
                val upH = if (total <= 0f) 0f else (b.uptimeMillis / total) * totalH
                val downH = totalH - upH
                val baseY = size.height

                // downtime (bottom, red)
                if (downH > 0f) {
                    drawRect(
                        color = OfflineRed,
                        topLeft = Offset(x, baseY - downH),
                        size = Size(barWidth, downH),
                    )
                }
                // uptime (stacked on top, green)
                if (upH > 0f) {
                    drawRect(
                        color = OnlineGreen,
                        topLeft = Offset(x, baseY - totalH),
                        size = Size(barWidth, upH),
                    )
                }
                // baseline for empty buckets
                if (totalH <= 0f) {
                    drawRect(
                        color = Color(0x33888888),
                        topLeft = Offset(x, baseY - 2f),
                        size = Size(barWidth, 2f),
                    )
                }
            }
        }
    }
}
