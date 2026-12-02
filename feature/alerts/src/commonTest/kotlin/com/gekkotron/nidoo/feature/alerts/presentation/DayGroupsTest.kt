package com.gekkotron.nidoo.feature.alerts.presentation

import com.gekkotron.nidoo.alerts.demo.DemoAlerts
import com.gekkotron.nidoo.format.LocalDay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class DayGroupsTest {
    private val now = Instant.parse("2026-10-07T12:00:00Z")
    private val today = LocalDay(2026, 10, 7)

    @Test
    fun alertsAreGroupedUnderTodayYesterdayAndADateNewestFirst() {
        val sections = groupByDay(DemoAlerts.all(now), "UTC", today)
        assertEquals(listOf(DayLabel.Today, DayLabel.Yesterday, DayLabel.On(LocalDay(2026, 10, 5))), sections.map { it.label })
        assertEquals(listOf("demo-security", "demo-camera", "demo-alarm", "demo-energy"), sections[0].alerts.map { it.id })
        assertEquals(listOf("demo-climate"), sections[1].alerts.map { it.id })
        assertEquals(listOf("demo-system"), sections[2].alerts.map { it.id })
    }

    @Test
    fun theDayIsTheViewersNotUtc() {
        val lateEvening = DemoAlerts.all(now).first().copy(sentAt = Instant.parse("2026-10-06T23:30:00Z"))
        assertEquals(DayLabel.Today, groupByDay(listOf(lateEvening), "Europe/Paris", today).single().label)
        assertEquals(DayLabel.Yesterday, groupByDay(listOf(lateEvening), "UTC", today).single().label)
    }

    @Test
    fun groupByDayUsesTheLocalZone() {
        val alert = DemoAlerts.all(now).first().copy(sentAt = Instant.fromEpochSeconds(1764631800))
        val december2 = LocalDay(2025, 12, 2)
        assertEquals(DayLabel.Today, groupByDay(listOf(alert), "Europe/Paris", december2).single().label)
        assertEquals(DayLabel.Yesterday, groupByDay(listOf(alert), "UTC", december2).single().label)
    }

    @Test
    fun anOutOfOrderListStillMakesOneSectionPerDay() {
        val a = DemoAlerts.all(now)
        val shuffled = listOf(a[0], a[4], a[1])
        assertEquals(listOf(DayLabel.Today, DayLabel.Yesterday), groupByDay(shuffled, "UTC", today).map { it.label })
        assertEquals(listOf("demo-security", "demo-camera"), groupByDay(shuffled, "UTC", today)[0].alerts.map { it.id })
    }

    @Test
    fun noAlertsNoSections() {
        assertEquals(emptyList(), groupByDay(emptyList(), "UTC", today))
    }

    @Test
    fun yesterdayCrossesAMonthBoundary() {
        val alert = DemoAlerts.all(now).first().copy(sentAt = Instant.parse("2026-09-30T10:00:00Z"))
        assertEquals(DayLabel.Yesterday, groupByDay(listOf(alert), "UTC", LocalDay(2026, 10, 1)).single().label)
    }

    @Test
    fun daysStayCorrectAcrossADstChangeInANonUtcZone() {
        // Paris leaves DST on 2026-10-25 (25 hour day); 23:59 local on the 24th is still "yesterday".
        val dayToday = LocalDay(2026, 10, 25)
        val a = DemoAlerts.all(now)
        val justAfterMidnight = a[0].copy(id = "x", sentAt = Instant.parse("2026-10-24T22:00:00Z")) // 00:00 on the 25th (CEST)
        val beforeMidnight = a[1].copy(id = "y", sentAt = Instant.parse("2026-10-24T21:59:00Z")) // 23:59 on the 24th
        val lateOnThe25th = a[2].copy(id = "z", sentAt = Instant.parse("2026-10-25T22:30:00Z")) // 23:30 on the 25th (CET)
        val sections = groupByDay(listOf(lateOnThe25th, justAfterMidnight, beforeMidnight), "Europe/Paris", dayToday)
        assertEquals(listOf(DayLabel.Today, DayLabel.Yesterday), sections.map { it.label })
        assertEquals(listOf("z", "x"), sections[0].alerts.map { it.id })
        assertEquals(listOf("y"), sections[1].alerts.map { it.id })
    }
}
