package com.statusmonitor.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.statusmonitor.app.core.engine.StatsAggregator
import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.PeriodStats
import com.statusmonitor.app.core.model.Session
import com.statusmonitor.app.core.model.StatsBucket
import com.statusmonitor.app.core.model.StatsPeriod
import com.statusmonitor.app.data.repository.MonitorRepository
import com.statusmonitor.app.export.CsvExporter
import com.statusmonitor.app.export.PdfExporter
import com.statusmonitor.app.notifications.NotificationHelper
import com.statusmonitor.app.worker.StatusCheckWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class DetailState(
    val service: MonitoredService? = null,
    val period: StatsPeriod = StatsPeriod.DAILY,
    val stats: PeriodStats? = null,
    val buckets: List<StatsBucket> = emptyList(),
    val sessions: List<Session> = emptyList(),
    val loading: Boolean = false,
)

class MonitorViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = MonitorRepository.get(app)

    val services: StateFlow<List<MonitoredService>> =
        repo.observeServices().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _sourceId = MutableStateFlow(repo.provider.sourceId)
    val sourceId: StateFlow<String> = _sourceId.asStateFlow()

    private val _detail = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _detail.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        NotificationHelper.ensureChannels(app)
        viewModelScope.launch {
            repo.seedDemoDataIfEmpty()
            StatusCheckWorker.schedule(app)
            startForegroundLoop()
        }
    }

    /**
     * Lightweight in-memory loop for live UI updates while the app is open.
     * Ticks on a short base interval but only probes services whose OWN
     * configured interval has elapsed (via [MonitorRepository.checkDue]), so a
     * 30s service and a 5m service are each honoured independently.
     */
    private suspend fun startForegroundLoop() {
        val baseTickMs = 5_000L
        while (viewModelScope.isActive) {
            runCatching {
                repo.checkDue().forEach {
                    NotificationHelper.notifyStatusChange(getApplication(), it)
                }
            }
            // Refresh the open detail screen if any.
            _detail.value.service?.let { loadDetail(it.id, _detail.value.period) }
            delay(baseTickMs)
        }
    }

    fun setSource(useMock: Boolean) {
        if (useMock) repo.useMockProvider() else repo.useHttpProvider()
        _sourceId.value = repo.provider.sourceId
    }

    fun addService(name: String, endpoint: String, intervalSeconds: Int) {
        if (name.isBlank() || endpoint.isBlank()) return
        viewModelScope.launch { repo.addService(name, endpoint, intervalSeconds) }
    }

    fun deleteService(id: Long) = viewModelScope.launch { repo.deleteService(id) }

    fun toggleEnabled(service: MonitoredService) =
        viewModelScope.launch { repo.setEnabled(service.id, !service.enabled) }

    fun checkNow(service: MonitoredService) = viewModelScope.launch {
        val outcome = repo.checkService(service)
        NotificationHelper.notifyStatusChange(getApplication(), outcome)
        _detail.value.service?.let { if (it.id == service.id) loadDetail(it.id, _detail.value.period) }
    }

    fun loadDetail(serviceId: Long, period: StatsPeriod) = viewModelScope.launch {
        _detail.value = _detail.value.copy(loading = true, period = period)
        val service = repo.getService(serviceId) ?: return@launch
        val (start, end) = windowFor(period)
        val stats = repo.summarize(serviceId, start, end)
        val buckets = repo.buckets(serviceId, start, end, period)
        val sessions = repo.sessionsFor(serviceId, end)
        _detail.value = DetailState(service, period, stats, buckets, sessions, loading = false)
    }

    private fun windowFor(period: StatsPeriod): Pair<Long, Long> {
        val end = System.currentTimeMillis()
        val start = when (period) {
            StatsPeriod.DAILY -> StatsAggregator.daysAgo(1)
            StatsPeriod.WEEKLY -> StatsAggregator.daysAgo(7)
            StatsPeriod.MONTHLY -> StatsAggregator.daysAgo(30)
        }
        return start to end
    }

    fun exportCsv() = viewModelScope.launch {
        val d = _detail.value
        val service = d.service ?: return@launch
        val file = CsvExporter.exportSessions(getApplication(), service, d.sessions)
        shareFile(file, "text/csv")
    }

    fun exportPdf() = viewModelScope.launch {
        val d = _detail.value
        val service = d.service ?: return@launch
        val stats = d.stats ?: return@launch
        val file = PdfExporter.exportSummary(getApplication(), service, stats, d.sessions)
        shareFile(file, "application/pdf")
    }

    private fun shareFile(file: File, mime: String) {
        val context: Context = getApplication()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        _message.value = file.name
    }

    fun clearMessage() { _message.value = null }
}
