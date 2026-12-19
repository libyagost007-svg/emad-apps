package com.statusmonitor.app.engine

import com.statusmonitor.app.core.engine.SessionEngine
import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.core.model.StatusEvent
import com.statusmonitor.app.export.CsvBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class CsvBuilderTest {

    private val zone = ZoneId.of("UTC")

    @Test
    fun sessionsCsvHasHeaderAndRowPerSession() {
        val service = MonitoredService(id = 1L, name = "Main API", endpoint = "https://api.example.com")
        val events = listOf(
            StatusEvent(1L, ServiceStatus.ONLINE, 0),
            StatusEvent(1L, ServiceStatus.OFFLINE, 10_000),
        )
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 20_000)
        val csv = CsvBuilder.sessionsCsv(service, sessions, zone)
        val lines = csv.trim().split("\n")
        assertEquals("service,status,start,end,duration,open", lines[0])
        assertEquals(1 + sessions.size, lines.size)
        assertTrue(lines[1].startsWith("Main API,ONLINE,"))
    }

    @Test
    fun fieldsWithCommasAreQuoted() {
        val service = MonitoredService(id = 1L, name = "A, B", endpoint = "x")
        val events = listOf(StatusEvent(1L, ServiceStatus.ONLINE, 0))
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 1000)
        val csv = CsvBuilder.sessionsCsv(service, sessions, zone)
        assertTrue(csv.contains("\"A, B\""))
    }
}
