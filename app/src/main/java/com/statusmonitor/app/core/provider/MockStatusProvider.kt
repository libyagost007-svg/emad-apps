package com.statusmonitor.app.core.provider

import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.core.model.StatusEvent
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random

/**
 * Simulated data source. Produces plausible up/down behaviour so the whole
 * pipeline (engine → storage → stats → charts → notifications) can be exercised
 * end-to-end with zero external dependencies.
 *
 * Behaviour is seeded by the service id + a coarse time slice, so results are
 * stable within a slice but evolve over time, and each service behaves
 * differently. Roughly ~92% uptime with occasional multi-check outages.
 */
class MockStatusProvider(
    private val outageProbability: Double = 0.08,
    private val sliceMillis: Long = 30_000L,
) : StatusProvider {

    override val sourceId: String = "mock"

    override suspend fun probe(service: MonitoredService): ProbeResult {
        // Simulate a little network latency.
        delay(40L)
        val slice = System.currentTimeMillis() / sliceMillis
        val reachable = reachableAt(service.id, slice)
        return if (reachable) {
            ProbeResult(ServiceStatus.ONLINE, latencyMillis = 20L + abs(seed(service.id, slice)) % 180, detail = "mock 200")
        } else {
            ProbeResult(ServiceStatus.OFFLINE, latencyMillis = null, detail = "mock timeout")
        }
    }

    private fun seed(serviceId: Long, slice: Long): Long =
        (serviceId * 1_000_003L) xor (slice * 2_654_435_761L.toInt())

    private fun reachableAt(serviceId: Long, slice: Long): Boolean {
        val rng = Random(seed(serviceId, slice))
        return rng.nextDouble() >= outageProbability
    }

    /**
     * Generate a backfill of historical events for [service] from
     * [fromMillis] to [toMillis], one per [stepMillis]. Used to seed demo data
     * so stats and charts have something to show on first launch.
     */
    fun backfill(
        service: MonitoredService,
        fromMillis: Long,
        toMillis: Long,
        stepMillis: Long = 5 * 60_000L,
    ): List<StatusEvent> {
        val events = ArrayList<StatusEvent>()
        var t = fromMillis
        while (t <= toMillis) {
            val slice = t / sliceMillis
            val reachable = reachableAt(service.id, slice)
            events.add(
                StatusEvent(
                    serviceId = service.id,
                    status = ServiceStatus.fromBoolean(reachable),
                    timestampMillis = t,
                    latencyMillis = if (reachable) 20L + abs(seed(service.id, slice)) % 180 else null,
                    detail = if (reachable) "mock 200" else "mock timeout",
                )
            )
            t += stepMillis
        }
        return events
    }
}
