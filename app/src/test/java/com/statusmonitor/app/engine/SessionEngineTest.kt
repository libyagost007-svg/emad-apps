package com.statusmonitor.app.engine

import com.statusmonitor.app.core.engine.SessionEngine
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.core.model.StatusEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionEngineTest {

    private fun ev(status: ServiceStatus, t: Long) = StatusEvent(serviceId = 1L, status = status, timestampMillis = t)

    @Test
    fun emptyEventsProduceNoSessions() {
        assertTrue(SessionEngine.buildSessions(emptyList()).isEmpty())
    }

    @Test
    fun singleEventProducesOneOpenSession() {
        val sessions = SessionEngine.buildSessions(listOf(ev(ServiceStatus.ONLINE, 1000)), asOfMillis = 5000)
        assertEquals(1, sessions.size)
        assertEquals(ServiceStatus.ONLINE, sessions[0].status)
        assertEquals(4000L, sessions[0].durationMillis)
        assertTrue(sessions[0].isOpen)
    }

    @Test
    fun transitionsSplitIntoSessionsWithCorrectDurations() {
        val events = listOf(
            ev(ServiceStatus.ONLINE, 0),
            ev(ServiceStatus.OFFLINE, 10_000),
            ev(ServiceStatus.ONLINE, 15_000),
        )
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 20_000)
        assertEquals(3, sessions.size)
        assertEquals(10_000L, sessions[0].durationMillis) // online 0..10k
        assertEquals(ServiceStatus.OFFLINE, sessions[1].status)
        assertEquals(5_000L, sessions[1].durationMillis)  // offline 10k..15k
        assertEquals(5_000L, sessions[2].durationMillis)  // online 15k..20k (open)
        assertTrue(sessions[2].isOpen)
    }

    @Test
    fun consecutiveIdenticalStatesAreMerged() {
        val events = listOf(
            ev(ServiceStatus.ONLINE, 0),
            ev(ServiceStatus.ONLINE, 5_000),
            ev(ServiceStatus.ONLINE, 9_000),
            ev(ServiceStatus.OFFLINE, 10_000),
        )
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 12_000)
        assertEquals(2, sessions.size)
        assertEquals(10_000L, sessions[0].durationMillis)
        assertEquals(2_000L, sessions[1].durationMillis)
    }

    @Test
    fun unsortedEventsAreHandled() {
        val events = listOf(
            ev(ServiceStatus.OFFLINE, 10_000),
            ev(ServiceStatus.ONLINE, 0),
        )
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 12_000)
        assertEquals(ServiceStatus.ONLINE, sessions[0].status)
        assertEquals(10_000L, sessions[0].durationMillis)
    }

    @Test
    fun clipRestrictsToWindow() {
        val sessions = SessionEngine.buildSessions(listOf(ev(ServiceStatus.ONLINE, 0)), asOfMillis = 100_000)
        val clipped = SessionEngine.clip(sessions[0], 20_000, 50_000)!!
        assertEquals(20_000L, clipped.startMillis)
        assertEquals(50_000L, clipped.endMillis)
        assertEquals(30_000L, clipped.durationMillis)
    }

    @Test
    fun totalDurationSumsByStatus() {
        val events = listOf(
            ev(ServiceStatus.ONLINE, 0),
            ev(ServiceStatus.OFFLINE, 10_000),
            ev(ServiceStatus.ONLINE, 15_000),
        )
        val sessions = SessionEngine.buildSessions(events, asOfMillis = 25_000)
        assertEquals(20_000L, SessionEngine.totalDurationOf(sessions, ServiceStatus.ONLINE))
        assertEquals(5_000L, SessionEngine.totalDurationOf(sessions, ServiceStatus.OFFLINE))
    }
}
