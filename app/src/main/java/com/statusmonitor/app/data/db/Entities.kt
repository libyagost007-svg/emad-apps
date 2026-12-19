package com.statusmonitor.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.core.model.StatusEvent

@Entity(tableName = "services")
data class MonitoredServiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val endpoint: String,
    @ColumnInfo(name = "interval_seconds") val checkIntervalSeconds: Int = 60,
    val enabled: Boolean = true,
    @ColumnInfo(name = "last_status") val lastStatus: ServiceStatus = ServiceStatus.UNKNOWN,
    @ColumnInfo(name = "last_checked") val lastCheckedMillis: Long? = null,
) {
    fun toDomain() = MonitoredService(
        id = id,
        name = name,
        endpoint = endpoint,
        checkIntervalSeconds = checkIntervalSeconds,
        enabled = enabled,
        lastStatus = lastStatus,
        lastCheckedMillis = lastCheckedMillis,
    )

    companion object {
        fun fromDomain(s: MonitoredService) = MonitoredServiceEntity(
            id = s.id,
            name = s.name,
            endpoint = s.endpoint,
            checkIntervalSeconds = s.checkIntervalSeconds,
            enabled = s.enabled,
            lastStatus = s.lastStatus,
            lastCheckedMillis = s.lastCheckedMillis,
        )
    }
}

@Entity(
    tableName = "status_events",
    foreignKeys = [
        ForeignKey(
            entity = MonitoredServiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["service_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("service_id"), Index(value = ["service_id", "timestamp"])],
)
data class StatusEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "service_id") val serviceId: Long,
    val status: ServiceStatus,
    val timestamp: Long,
    @ColumnInfo(name = "latency_ms") val latencyMillis: Long? = null,
    val detail: String? = null,
) {
    fun toDomain() = StatusEvent(
        serviceId = serviceId,
        status = status,
        timestampMillis = timestamp,
        latencyMillis = latencyMillis,
        detail = detail,
    )

    companion object {
        fun fromDomain(e: StatusEvent) = StatusEventEntity(
            serviceId = e.serviceId,
            status = e.status,
            timestamp = e.timestampMillis,
            latencyMillis = e.latencyMillis,
            detail = e.detail,
        )
    }
}
