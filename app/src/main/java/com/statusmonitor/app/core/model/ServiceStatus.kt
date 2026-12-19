package com.statusmonitor.app.core.model

/**
 * The availability state of a monitored entity at a point in time.
 *
 * This is deliberately generic: the engine never assumes the entity is a
 * server, a device, or anything else — it only reasons about ONLINE / OFFLINE
 * transitions. The meaning of "online" is defined entirely by the
 * [com.statusmonitor.app.core.provider.StatusProvider] that produces the events.
 */
enum class ServiceStatus {
    ONLINE,
    OFFLINE,
    UNKNOWN;

    val isOnline: Boolean get() = this == ONLINE

    companion object {
        fun fromBoolean(reachable: Boolean): ServiceStatus =
            if (reachable) ONLINE else OFFLINE
    }
}
