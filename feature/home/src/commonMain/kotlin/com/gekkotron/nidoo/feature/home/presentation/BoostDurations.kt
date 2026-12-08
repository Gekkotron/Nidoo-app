package com.gekkotron.nidoo.feature.home.presentation

import kotlin.math.abs

/** A boost length in minutes, and whether it came from the Custom control rather than a preset chip. */
internal data class BoostChoice(val minutes: Int, val custom: Boolean)

/** How a boost length reads: `30 min`, `2 h` or `4 h 30`. */
internal sealed interface DurationLabel {
    data class Minutes(val minutes: Int) : DurationLabel
    data class Hours(val hours: Int) : DurationLabel
    data class HoursHalf(val hours: Int) : DurationLabel
}

/** The boost lengths the sheet offers (spec 2026-12-08-boost-durations-design.md). */
internal object BoostDurations {
    /** The preset chips, in minutes. 1 h is the default. */
    val PRESETS = listOf(60, 90, 120, 180)
    const val MIN = 30
    const val MAX = 720
    const val STEP = 30

    /** Where Custom starts: the next length after the 3 h chip. */
    const val CUSTOM_START = 240

    /** A running boost reopens on a preset when its time left is this close to it. */
    private const val SNAP = 15

    /** The choice a running boost with [remainingMin] left reopens on. */
    fun reopen(remainingMin: Long): BoostChoice {
        val nearest = PRESETS.minBy { abs(it - remainingMin) }
        if (abs(nearest - remainingMin) <= SNAP) return BoostChoice(nearest, custom = false)
        val rounded = ((remainingMin + STEP / 2) / STEP * STEP).coerceIn(MIN.toLong(), MAX.toLong())
        return BoostChoice(rounded.toInt(), custom = true)
    }

    /** [minutes] moved by [delta], kept within [MIN]..[MAX]. */
    fun step(minutes: Int, delta: Int): Int = (minutes + delta).coerceIn(MIN, MAX)

    fun label(minutes: Int): DurationLabel = when {
        minutes < 60 -> DurationLabel.Minutes(minutes)
        minutes % 60 == 0 -> DurationLabel.Hours(minutes / 60)
        else -> DurationLabel.HoursHalf(minutes / 60)
    }
}
