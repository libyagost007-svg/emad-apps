package com.statusmonitor.app.core.model

/**
 * A single observation of a service's status at [timestampMillis] (epoch UTC).
 *
 * Events are the raw, append-only record. Sessions and statistics are *derived*
 * from a stream of events by [com.statusmonitor.app.core.engine.SessionEngine];
 * this keeps the data source completely decoupled from the analytics.
 *
 * [latencyMillis] is optional diagnostic metadata (e.g. HTTP response time);
 * null for sources that don't measure it.
 */
data class StatusEvent(
    val serviceId: Long,
    val status: ServiceStatus,
    val timestampMillis: Long,
    val latencyMillis: Long? = null,
    val detail: String? = null,
)
