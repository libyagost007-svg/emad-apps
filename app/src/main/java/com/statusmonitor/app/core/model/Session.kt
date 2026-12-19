package com.statusmonitor.app.core.model

/**
 * A continuous span during which a service held a single [status].
 *
 * A session starts at the event that first established [status] and ends at the
 * next event that changed it. The final (still-running) session has
 * [endMillis] == [asOfMillis] and [isOpen] == true.
 */
data class Session(
    val serviceId: Long,
    val status: ServiceStatus,
    val startMillis: Long,
    val endMillis: Long,
    val isOpen: Boolean,
) {
    val durationMillis: Long get() = (endMillis - startMillis).coerceAtLeast(0L)
}
