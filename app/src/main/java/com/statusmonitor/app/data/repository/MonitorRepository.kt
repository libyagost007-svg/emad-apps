package com.statusmonitor.app.data.repository

import android.content.Context
import com.statusmonitor.app.core.engine.CheckScheduler
import com.statusmonitor.app.core.engine.SessionEngine
import com.statusmonitor.app.core.engine.StatsAggregator
import com.statusmonitor.app.core.settings.AppSettings
import com.statusmonitor.app.core.settings.SettingsStore
import com.statusmonitor.app.data.settings.SharedPrefsSettingsStore
import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.PeriodStats
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.core.model.Session
import com.statusmonitor.app.core.model.StatsBucket
import com.statusmonitor.app.core.model.StatsPeriod
import com.statusmonitor.app.core.model.StatusEvent
import com.statusmonitor.app.core.provider.HttpStatusProvider
import com.statusmonitor.app.core.provider.MockStatusProvider
import com.statusmonitor.app.core.provider.StatusProvider
import com.statusmonitor.app.data.db.AppDatabase
import com.statusmonitor.app.data.db.MonitoredServiceEntity
import com.statusmonitor.app.data.db.StatusEventEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.ZoneId

/** Outcome of a single check, carrying enough info to drive notifications. */
data class ProbeOutcome(
    val service: MonitoredService,
    val previous: ServiceStatus,
    val current: ServiceStatus,
    val changed: Boolean,
)

/**
 * Single source of truth. Coordinates the swappable [StatusProvider], Room
 * storage, and the pure engine/aggregator. The rest of the app depends on this,
 * not on Room or any provider directly.
 */
class MonitorRepository private constructor(
    private val db: AppDatabase,
    private val zoneId: ZoneId,
    private val settings: SettingsStore,
) {
    private val serviceDao = db.serviceDao()
    private val eventDao = db.statusEventDao()
    private val aggregator = StatsAggregator(zoneId)

    @Volatile
    var provider: StatusProvider = providerFor(AppSettings.loadSource(settings))
        private set

    private fun providerFor(sourceId: String): StatusProvider =
        if (sourceId == AppSettings.SOURCE_HTTP) HttpStatusProvider() else MockStatusProvider()

    /** Switch source AND persist the choice so it survives an app restart and is
     *  picked up by the background worker (which reads the same store). */
    fun setSource(useMock: Boolean) {
        val id = if (useMock) AppSettings.SOURCE_MOCK else AppSettings.SOURCE_HTTP
        AppSettings.saveSource(settings, id)
        provider = providerFor(id)
    }

    /** Re-apply the persisted source (used by a freshly started worker process). */
    fun applyPersistedSource() {
        provider = providerFor(AppSettings.loadSource(settings))
    }

    fun useMockProvider() = setSource(useMock = true)
    fun useHttpProvider() = setSource(useMock = false)

    fun observeServices(): Flow<List<MonitoredService>> =
        serviceDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getService(id: Long): MonitoredService? = serviceDao.getById(id)?.toDomain()

    suspend fun addService(name: String, endpoint: String, intervalSeconds: Int): Long =
        serviceDao.insert(
            MonitoredServiceEntity(
                name = name.trim(),
                endpoint = endpoint.trim(),
                checkIntervalSeconds = intervalSeconds.coerceIn(10, 86_400),
            )
        )

    suspend fun deleteService(id: Long) = serviceDao.delete(id)

    suspend fun setEnabled(id: Long, enabled: Boolean) = serviceDao.setEnabled(id, enabled)

    /**
     * Probe one service through the active provider. Persists an event only on a
     * status *transition* (edge-triggered), so the event log stays compact while
     * remaining a complete record of the service's availability history.
     */
    suspend fun checkService(service: MonitoredService, nowMillis: Long = System.currentTimeMillis()): ProbeOutcome {
        val result = provider.probe(service)
        val previous = service.lastStatus
        val latest = eventDao.getLatest(service.id)
        val changed = latest == null || latest.status != result.status

        if (changed) {
            eventDao.insert(
                StatusEventEntity.fromDomain(
                    StatusEvent(
                        serviceId = service.id,
                        status = result.status,
                        timestampMillis = nowMillis,
                        latencyMillis = result.latencyMillis,
                        detail = result.detail,
                    )
                )
            )
        }
        serviceDao.updateLastStatus(service.id, result.status, nowMillis)
        return ProbeOutcome(service, previous, result.status, changed && previous != ServiceStatus.UNKNOWN)
    }

    suspend fun checkAllEnabled(nowMillis: Long = System.currentTimeMillis()): List<ProbeOutcome> =
        serviceDao.getEnabled().map { checkService(it.toDomain(), nowMillis) }

    /** Check only the services whose own interval has elapsed (per-service timing). */
    suspend fun checkDue(nowMillis: Long = System.currentTimeMillis()): List<ProbeOutcome> {
        val enabled = serviceDao.getEnabled().map { it.toDomain() }
        return CheckScheduler.dueServices(enabled, nowMillis).map { checkService(it, nowMillis) }
    }

    // ---- Analytics ----

    suspend fun sessionsFor(serviceId: Long, asOfMillis: Long = System.currentTimeMillis()): List<Session> {
        val events = eventDao.getForService(serviceId).map { it.toDomain() }
        return SessionEngine.buildSessions(events, asOfMillis)
    }

    suspend fun summarize(
        serviceId: Long,
        windowStart: Long,
        windowEnd: Long,
    ): PeriodStats {
        val sessions = sessionsFor(serviceId, windowEnd)
        return aggregator.summarize(sessions, windowStart, windowEnd)
    }

    suspend fun buckets(
        serviceId: Long,
        windowStart: Long,
        windowEnd: Long,
        period: StatsPeriod,
    ): List<StatsBucket> {
        val sessions = sessionsFor(serviceId, windowEnd)
        return aggregator.bucketize(sessions, windowStart, windowEnd, period)
    }

    suspend fun eventsFor(serviceId: Long): List<StatusEvent> =
        eventDao.getForService(serviceId).map { it.toDomain() }

    // ---- Demo seeding ----

    /** On first launch, create sample services and a week of simulated history. */
    suspend fun seedDemoDataIfEmpty() {
        if (serviceDao.count() > 0) return
        val mock = MockStatusProvider()
        val now = System.currentTimeMillis()
        val weekAgo = now - 7L * 24 * 60 * 60 * 1000
        val samples = listOf(
            Triple("خادم الويب الرئيسي", "https://example.com", 60),
            Triple("بوابة الدفع", "https://api.example.org/health", 30),
            Triple("قاعدة البيانات", "db.internal.example", 120),
        )
        for ((name, endpoint, interval) in samples) {
            val id = serviceDao.insert(
                MonitoredServiceEntity(name = name, endpoint = endpoint, checkIntervalSeconds = interval)
            )
            val service = MonitoredService(id = id, name = name, endpoint = endpoint)
            // Compress backfilled transitions: store edges only.
            val raw = mock.backfill(service, weekAgo, now)
            val edges = ArrayList<StatusEventEntity>()
            var prev: ServiceStatus? = null
            for (e in raw) {
                if (e.status != prev) {
                    edges.add(StatusEventEntity.fromDomain(e))
                    prev = e.status
                }
            }
            eventDao.insertAll(edges)
            edges.lastOrNull()?.let { serviceDao.updateLastStatus(id, it.status, now) }
        }
    }

    companion object {
        @Volatile private var INSTANCE: MonitorRepository? = null

        fun get(context: Context, zoneId: ZoneId = ZoneId.systemDefault()): MonitorRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: MonitorRepository(
                    AppDatabase.get(context),
                    zoneId,
                    SharedPrefsSettingsStore(context),
                ).also { INSTANCE = it }
            }
    }
}
