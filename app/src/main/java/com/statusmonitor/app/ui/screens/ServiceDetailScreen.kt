package com.statusmonitor.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.statusmonitor.app.R
import com.statusmonitor.app.core.model.Session
import com.statusmonitor.app.core.model.StatsPeriod
import com.statusmonitor.app.core.util.TimeFormat
import com.statusmonitor.app.ui.DetailState
import com.statusmonitor.app.ui.components.StatusBadge
import com.statusmonitor.app.ui.components.UptimeBarChart
import com.statusmonitor.app.ui.theme.StatusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceDetailScreen(
    state: DetailState,
    onBack: () -> Unit,
    onPeriod: (StatsPeriod) -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
) {
    val service = state.service
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(service?.name ?: stringResource(R.string.title_detail)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        service?.endpoint ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    service?.let { StatusBadge(it.lastStatus) }
                }
            }

            item { PeriodSelector(state.period, onPeriod) }

            item {
                val stats = state.stats
                if (stats != null) {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                stringResource(R.string.uptime_percent, TimeFormat.percent(stats.uptimeRatio)),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = StatusColors.online(),
                            )
                            Spacer(Modifier.height(12.dp))
                            UptimeBarChart(state.buckets)
                            Spacer(Modifier.height(12.dp))
                            StatRow(stringResource(R.string.stats_total_uptime), TimeFormat.duration(stats.uptimeMillis))
                            StatRow(stringResource(R.string.stats_total_downtime), TimeFormat.duration(stats.downtimeMillis))
                            StatRow(stringResource(R.string.stats_outages), stats.outageCount.toString())
                            StatRow(stringResource(R.string.stats_avg_session), TimeFormat.duration(stats.averageOnlineSessionMillis))
                            StatRow(stringResource(R.string.stats_longest_session), TimeFormat.duration(stats.longestOnlineSessionMillis))
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onExportCsv, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_export_csv))
                    }
                    OutlinedButton(onClick = onExportPdf, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_export_pdf))
                    }
                }
            }

            item {
                Text(
                    stringResource(R.string.stats_sessions),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (state.sessions.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.stats_no_data),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(state.sessions.reversed()) { session -> SessionRow(session) }
            }
        }
    }
}

@Composable
private fun PeriodSelector(selected: StatsPeriod, onSelect: (StatsPeriod) -> Unit) {
    val options = listOf(
        StatsPeriod.DAILY to stringResource(R.string.stats_daily),
        StatsPeriod.WEEKLY to stringResource(R.string.stats_weekly),
        StatsPeriod.MONTHLY to stringResource(R.string.stats_monthly),
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (period, label) ->
            SegmentedButton(
                selected = selected == period,
                onClick = { onSelect(period) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label) }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SessionRow(session: Session) {
    val color = if (session.status.isOnline) StatusColors.online() else StatusColors.offline()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusBadge(session.status)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(TimeFormat.timestamp(session.startMillis), style = MaterialTheme.typography.bodySmall)
            Text(
                TimeFormat.duration(session.durationMillis),
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    HorizontalDivider()
}
