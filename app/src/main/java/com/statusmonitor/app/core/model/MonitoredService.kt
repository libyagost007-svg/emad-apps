package com.statusmonitor.app.core.model

/**
 * A domain entity the user has chosen to monitor.
 *
 * [endpoint] is interpreted by the active provider — an HTTP URL for the real
 * provider, or an arbitrary label for the mock provider. The engine itself is
 * agnostic to what it means.
 */
data class MonitoredService(
    val id: Long = 0L,
    val name: String,
    val endpoint: String,
    val checkIntervalSeconds: Int = 60,
    val enabled: Boolean = true,
    val lastStatus: ServiceStatus = ServiceStatus.UNKNOWN,
    val lastCheckedMillis: Long? = null,
)
