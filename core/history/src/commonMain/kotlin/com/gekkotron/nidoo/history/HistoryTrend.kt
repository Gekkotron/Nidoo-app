package com.gekkotron.nidoo.history

import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.Kind

/** The last 24 hours of an entity's reading, for the mini curve in its sheet (history entry points spec). */
data class HistoryTrend(val values: List<Double>, val step: Boolean)

/**
 * [entity]'s last 24 hours, or null when it has no history, the service gave no series, or there are fewer than two
 * points to draw. A binary sensor charts as steps of each bucket's max ("was active at any point"), as on the
 * History screen.
 */
suspend fun HistoryClient.trend24h(entity: Entity): HistoryTrend? {
    val ref = HistoryRefs.of(entity) ?: return null
    val points = (series(ref, HistoryRange.H24) as? HistoryResult.Ok)?.value?.points ?: return null
    if (points.size < 2) return null
    val binary = entity.kind == Kind.BINARY_SENSOR
    return HistoryTrend(points.map { if (binary) it.max else it.mean }, step = binary)
}
