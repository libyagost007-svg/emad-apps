package com.statusmonitor.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.statusmonitor.app.R
import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.util.TimeFormat
import com.statusmonitor.app.ui.components.StatusBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicesScreen(
    services: List<MonitoredService>,
    sourceId: String,
    onOpen: (Long) -> Unit,
    onAdd: (String, String, Int) -> Unit,
    onDelete: (Long) -> Unit,
    onCheck: (MonitoredService) -> Unit,
    onToggleSource: (Boolean) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_services)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                actions = {
                    val isMock = sourceId == "mock"
                    FilterChip(
                        selected = isMock,
                        onClick = { onToggleSource(!isMock) },
                        label = {
                            Text(
                                if (isMock) stringResource(R.string.source_mock)
                                else stringResource(R.string.source_http)
                            )
                        },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text(stringResource(R.string.add_service)) },
            )
        },
    ) { padding ->
        if (services.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.no_services),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(services, key = { it.id }) { service ->
                    ServiceCard(service, onOpen, onDelete, onCheck)
                }
            }
        }
    }

    if (showAdd) {
        AddServiceDialog(
            onDismiss = { showAdd = false },
            onConfirm = { name, endpoint, interval ->
                onAdd(name, endpoint, interval)
                showAdd = false
            },
        )
    }
}

@Composable
private fun ServiceCard(
    service: MonitoredService,
    onOpen: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onCheck: (MonitoredService) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onOpen(service.id) },
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    service.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                StatusBadge(service.lastStatus)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                service.endpoint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            service.lastCheckedMillis?.let {
                Text(
                    stringResource(R.string.last_checked, TimeFormat.timestamp(it)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onCheck(service) }) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_check_now))
                }
                TextButton(onClick = { onDelete(service.id) }) {
                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_delete))
                }
            }
        }
    }
}

@Composable
private fun AddServiceDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var interval by remember { mutableStateOf("60") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_service)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.service_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = endpoint, onValueChange = { endpoint = it },
                    label = { Text(stringResource(R.string.service_endpoint)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = interval, onValueChange = { interval = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.service_interval)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, endpoint, interval.toIntOrNull() ?: 60) },
                enabled = name.isNotBlank() && endpoint.isNotBlank(),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
