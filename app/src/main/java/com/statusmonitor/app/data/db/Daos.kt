package com.statusmonitor.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.statusmonitor.app.core.model.ServiceStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface ServiceDao {
    @Query("SELECT * FROM services ORDER BY name")
    fun observeAll(): Flow<List<MonitoredServiceEntity>>

    @Query("SELECT * FROM services WHERE enabled = 1")
    suspend fun getEnabled(): List<MonitoredServiceEntity>

    @Query("SELECT * FROM services WHERE id = :id")
    suspend fun getById(id: Long): MonitoredServiceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(service: MonitoredServiceEntity): Long

    @Update
    suspend fun update(service: MonitoredServiceEntity)

    @Query("UPDATE services SET last_status = :status, last_checked = :checkedAt WHERE id = :id")
    suspend fun updateLastStatus(id: Long, status: ServiceStatus, checkedAt: Long)

    @Query("UPDATE services SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM services WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM services")
    suspend fun count(): Int
}

@Dao
interface StatusEventDao {
    @Insert
    suspend fun insert(event: StatusEventEntity): Long

    @Insert
    suspend fun insertAll(events: List<StatusEventEntity>)

    @Query("SELECT * FROM status_events WHERE service_id = :serviceId ORDER BY timestamp ASC")
    suspend fun getForService(serviceId: Long): List<StatusEventEntity>

    @Query(
        "SELECT * FROM status_events WHERE service_id = :serviceId " +
            "AND timestamp >= :fromMillis AND timestamp < :toMillis ORDER BY timestamp ASC"
    )
    suspend fun getForServiceInRange(
        serviceId: Long,
        fromMillis: Long,
        toMillis: Long,
    ): List<StatusEventEntity>

    @Query("SELECT * FROM status_events WHERE service_id = :serviceId ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatest(serviceId: Long): StatusEventEntity?

    @Query("SELECT * FROM status_events WHERE service_id = :serviceId ORDER BY timestamp ASC")
    fun observeForService(serviceId: Long): Flow<List<StatusEventEntity>>

    @Query("DELETE FROM status_events WHERE service_id = :serviceId")
    suspend fun deleteForService(serviceId: Long)

    @Query("SELECT COUNT(*) FROM status_events WHERE service_id = :serviceId")
    suspend fun countForService(serviceId: Long): Int
}
