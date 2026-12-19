package com.statusmonitor.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.statusmonitor.app.core.model.StatsPeriod
import com.statusmonitor.app.ui.MonitorViewModel
import com.statusmonitor.app.ui.screens.ServiceDetailScreen
import com.statusmonitor.app.ui.screens.ServicesScreen
import com.statusmonitor.app.ui.theme.StatusMonitorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StatusMonitorTheme {
                val vm: MonitorViewModel = viewModel()

                // Ask for notification permission on Android 13+.
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { /* result handled by NotificationHelper at post time */ }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val services by vm.services.collectAsStateWithLifecycle()
                val sourceId by vm.sourceId.collectAsStateWithLifecycle()
                val detail by vm.detail.collectAsStateWithLifecycle()

                var openServiceId by rememberSaveable { mutableStateOf<Long?>(null) }

                // Reload detail when a service is opened, and also after process
                // restore (openServiceId is saved but the detail flow is not).
                LaunchedEffect(openServiceId) {
                    val id = openServiceId
                    if (id != null && detail.service?.id != id) {
                        vm.loadDetail(id, StatsPeriod.DAILY)
                    }
                }

                if (openServiceId == null) {
                    ServicesScreen(
                        services = services,
                        sourceId = sourceId,
                        onOpen = { id -> openServiceId = id },
                        onAdd = vm::addService,
                        onDelete = vm::deleteService,
                        onCheck = vm::checkNow,
                        onToggleSource = vm::setSource,
                    )
                } else {
                    ServiceDetailScreen(
                        state = detail,
                        onBack = { openServiceId = null },
                        onPeriod = { period -> openServiceId?.let { vm.loadDetail(it, period) } },
                        onExportCsv = vm::exportCsv,
                        onExportPdf = vm::exportPdf,
                    )
                }
            }
        }
    }
}
