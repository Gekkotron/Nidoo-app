package com.gekkotron.nidoo.feature.home.presentation

import kotlin.test.Test
import kotlin.test.assertEquals

class BoostDurationsTest {
    @Test
    fun presetsAreOneHourToThreeHours() {
        assertEquals(listOf(60, 90, 120, 180), BoostDurations.PRESETS)
    }

    @Test
    fun reopenSnapsToNearPreset() {
        assertEquals(BoostChoice(90, custom = false), BoostDurations.reopen(85))
        assertEquals(BoostChoice(180, custom = false), BoostDurations.reopen(195))
        assertEquals(BoostChoice(60, custom = false), BoostDurations.reopen(60))
    }

    @Test
    fun reopenFallsBackToCustom() {
        assertEquals(BoostChoice(240, custom = true), BoostDurations.reopen(250))
        assertEquals(BoostChoice(210, custom = true), BoostDurations.reopen(200))
    }

    @Test
    fun reopenClampsShortAndLong() {
        assertEquals(BoostChoice(30, custom = true), BoostDurations.reopen(-3))
        assertEquals(BoostChoice(30, custom = true), BoostDurations.reopen(5))
        assertEquals(BoostChoice(720, custom = true), BoostDurations.reopen(900))
    }

    @Test
    fun stepClamps() {
        assertEquals(30, BoostDurations.step(30, -BoostDurations.STEP))
        assertEquals(720, BoostDurations.step(720, BoostDurations.STEP))
        assertEquals(270, BoostDurations.step(240, BoostDurations.STEP))
    }

    @Test
    fun labels() {
        assertEquals(DurationLabel.Minutes(30), BoostDurations.label(30))
        assertEquals(DurationLabel.Hours(1), BoostDurations.label(60))
        assertEquals(DurationLabel.HoursHalf(1), BoostDurations.label(90))
        assertEquals(DurationLabel.HoursHalf(4), BoostDurations.label(270))
        assertEquals(DurationLabel.Hours(12), BoostDurations.label(720))
    }
}
