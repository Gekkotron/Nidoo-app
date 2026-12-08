package com.gekkotron.nidoo.designsystem.charts

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals

class SparklineGeometryTest {
    @Test fun pointsSpanTheWidthWithTheHighestValueOnTop() {
        assertEquals(
            listOf(Offset(0f, 10f), Offset(50f, 0f), Offset(100f, 5f)),
            sparklinePoints(listOf(0.0, 10.0, 5.0), width = 100f, height = 10f, step = false),
        )
    }

    @Test fun aFlatSeriesSitsInTheMiddle() {
        assertEquals(listOf(Offset(0f, 5f), Offset(100f, 5f)), sparklinePoints(listOf(3.0, 3.0), 100f, 10f, step = false))
    }

    @Test fun stepsHoldTheLastValueUntilTheNextSample() {
        assertEquals(
            listOf(Offset(0f, 10f), Offset(50f, 10f), Offset(50f, 0f), Offset(100f, 0f), Offset(100f, 10f)),
            sparklinePoints(listOf(0.0, 1.0, 0.0), 100f, 10f, step = true),
        )
    }

    @Test fun fewerThanTwoValuesDrawNothing() {
        assertEquals(emptyList(), sparklinePoints(listOf(1.0), 100f, 10f, step = false))
        assertEquals(emptyList(), sparklinePoints(emptyList(), 100f, 10f, step = true))
    }
}
