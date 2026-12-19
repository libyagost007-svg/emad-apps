package com.statusmonitor.app.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.data.db.AppDatabase
import com.statusmonitor.app.data.db.MonitoredServiceEntity
import com.statusmonitor.app.data.db.StatusEventEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatusEventDaoTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun teardown() = db.close()

    @Test
    fun insertAndQueryEventsInRange() = runTest {
        val serviceId = db.serviceDao().insert(
            MonitoredServiceEntity(name = "Svc", endpoint = "https://e.example")
        )
        val dao = db.statusEventDao()
        dao.insertAll(
            listOf(
                StatusEventEntity(serviceId = serviceId, status = ServiceStatus.ONLINE, timestamp = 1000),
                StatusEventEntity(serviceId = serviceId, status = ServiceStatus.OFFLINE, timestamp = 5000),
                StatusEventEntity(serviceId = serviceId, status = ServiceStatus.ONLINE, timestamp = 9000),
            )
        )
        val inRange = dao.getForServiceInRange(serviceId, 0, 6000)
        assertEquals(2, inRange.size)
        assertEquals(ServiceStatus.ONLINE, dao.getForService(serviceId).first().status)
        assertEquals(ServiceStatus.ONLINE, dao.getLatest(serviceId)?.status)
    }

    @Test
    fun deletingServiceCascadesEvents() = runTest {
        val id = db.serviceDao().insert(MonitoredServiceEntity(name = "S", endpoint = "e"))
        db.statusEventDao().insert(
            StatusEventEntity(serviceId = id, status = ServiceStatus.ONLINE, timestamp = 1)
        )
        db.serviceDao().delete(id)
        assertEquals(0, db.statusEventDao().countForService(id))
    }
}
