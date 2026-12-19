package com.statusmonitor.app.core.engine

import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.core.model.Session
import com.statusmonitor.app.core.model.StatusEvent

/**
 * Pure, deterministic engine that reconstructs availability [Session]s from a
 * raw stream of [StatusEvent]s. No Android, no coroutines, no I/O — which makes
 * it fully unit-testable on the JVM and keeps the data source swappable.
 *
 * Rules:
 *  - Events are sorted by timestamp (ties keep input order via stable sort).
 *  - Consecutive events with the SAME status are merged (no spurious sessions).
 *  - UNKNOWN events are treated as segment boundaries but never produce a
 *    measured ONLINE/OFFLINE session (we don't know the state during them).
 *  - The last segment stays "open" and is closed at [asOfMillis]
 *    (defaults to the last event's timestamp).
 */
object SessionEngine {

    fun buildSessions(
        events: List<StatusEvent>,
        asOfMillis: Long? = null,
    ): List<Session> {
        if (events.isEmpty()) return emptyList()

        val sorted = events.sortedBy { it.timestampMillis }
        val serviceId = sorted.first().serviceId
        val now = asOfMillis ?: sorted.last().timestampMillis

        val sessions = ArrayList<Session>()
        var segStatus = sorted.first().status
        var segStart = sorted.first().timestampMillis

        for (i in 1 until sorted.size) {
            val e = sorted[i]
            if (e.status == segStatus) continue // merge identical consecutive states
            // Close the current segment at this transition.
            sessions.add(
                Session(
                    serviceId = serviceId,
                    status = segStatus,
                    startMillis = segStart,
                    endMillis = e.timestampMillis,
                    isOpen = false,
                )
            )
            segStatus = e.status
            segStart = e.timestampMillis
        }

        // Close the trailing (open) segment at `now`.
        sessions.add(
            Session(
                serviceId = serviceId,
                status = segStatus,
                startMillis = segStart,
                endMillis = maxOf(segStart, now),
                isOpen = true,
            )
        )
        return sessions
    }

    /**
     * Clip a session to the window [windowStart, windowEnd). Returns null if the
     * session lies entirely outside the window. Used so a session that straddles
     * a day/week boundary contributes the correct amount to each bucket.
     */
    fun clip(session: Session, windowStart: Long, windowEnd: Long): Session? {
        val start = maxOf(session.startMillis, windowStart)
        val end = minOf(session.endMillis, windowEnd)
        if (end <= start) return null
        return session.copy(startMillis = start, endMillis = end, isOpen = false)
    }

    /** Total milliseconds a service spent in [status] across the given sessions. */
    fun totalDurationOf(sessions: List<Session>, status: ServiceStatus): Long =
        sessions.filter { it.status == status }.sumOf { it.durationMillis }
}
