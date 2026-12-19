package com.statusmonitor.app.core.provider

import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.ServiceStatus

/** Result of a single availability probe. */
data class ProbeResult(
    val status: ServiceStatus,
    val latencyMillis: Long? = null,
    val detail: String? = null,
)

/**
 * The single seam between the app and whatever actually tells it whether a
 * service is up. The monitoring engine, storage, stats and UI depend ONLY on
 * this interface — never on a concrete source. Swap the implementation
 * (mock, HTTP, or any future authorized source) without touching the rest.
 */
interface StatusProvider {
    /** Stable id of the data source, surfaced in the UI (e.g. "mock", "http"). */
    val sourceId: String

    /** Probe a single service once. Must not throw; failures map to OFFLINE. */
    suspend fun probe(service: MonitoredService): ProbeResult
}
