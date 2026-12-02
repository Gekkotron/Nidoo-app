package com.gekkotron.nidoo.feature.alerts.presentation

import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.format.LocalDay
import com.gekkotron.nidoo.format.localDay

sealed interface DayLabel {
    data object Today : DayLabel

    data object Yesterday : DayLabel

    data class On(val day: LocalDay) : DayLabel
}

data class DaySection(val label: DayLabel, val alerts: List<Alert>)

/**
 * One section per local day of `sentAt` (in [timeZoneId], null is the device's), in order of first appearance, so a
 * newest-first list stays newest first.
 */
fun groupByDay(alerts: List<Alert>, timeZoneId: String?, today: LocalDay): List<DaySection> {
    val byDay = LinkedHashMap<LocalDay, MutableList<Alert>>()
    alerts.forEach { byDay.getOrPut(localDay(it.sentAt.epochSeconds, timeZoneId)) { mutableListOf() } += it }
    return byDay.map { (day, list) ->
        val label = when (day.epochDay) {
            today.epochDay -> DayLabel.Today
            today.epochDay - 1 -> DayLabel.Yesterday
            else -> DayLabel.On(day)
        }
        DaySection(label, list)
    }
}
