package com.gekkotron.nidoo.history

import com.gekkotron.nidoo.model.Bindings
import com.gekkotron.nidoo.model.Capabilities
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.Kind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoryTrendTest {
    private object NoBindings : Bindings

    private fun entity(kind: Kind, unit: String? = "°C", id: String = "e") = Entity(
        uniqueId = id, deviceId = null, name = "E", kind = kind, deviceClass = null, unit = unit, icon = null,
        capabilities = Capabilities(), bindings = NoBindings,
    )

    private class FakeClient(private val answer: HistoryResult<Series>) : HistoryClient {
        val asked = mutableListOf<Pair<HistoryRef, HistoryRange>>()
        override val available: StateFlow<Boolean> = MutableStateFlow(true)
        override suspend fun series(ref: HistoryRef, range: HistoryRange): HistoryResult<Series> { asked += ref to range; return answer }
        override suspend fun daily(ref: HistoryRef, days: Int, scale: EnergyScale) = HistoryResult.Unavailable("x")
        override suspend fun today(ref: HistoryRef, scale: EnergyScale) = HistoryResult.Unavailable("x")
    }

    private val points = listOf(HistoryPoint(0, 50.0, 49.0, 51.0), HistoryPoint(600, 52.0, 51.0, 53.0))

    @Test
    fun `a numeric entity's trend is its last 24 hours of means`() = runTest {
        val client = FakeClient(HistoryResult.Ok(Series(600, points)))
        assertEquals(HistoryTrend(listOf(50.0, 52.0), step = false), client.trend24h(entity(Kind.WATER_HEATER, id = "ballon")))
        assertEquals(listOf(HistoryRef("ballon") to HistoryRange.H24), client.asked)
    }

    @Test
    fun `a binary sensor's trend uses each bucket's max, drawn as steps`() = runTest {
        val door = listOf(HistoryPoint(0, 0.2, 0.0, 1.0), HistoryPoint(600, 0.0, 0.0, 0.0))
        val client = FakeClient(HistoryResult.Ok(Series(600, door)))
        assertEquals(HistoryTrend(listOf(1.0, 0.0), step = true), client.trend24h(entity(Kind.BINARY_SENSOR, unit = null)))
    }

    @Test
    fun `no trend without a history ref, without an answer, or with fewer than two points`() = runTest {
        val ok = FakeClient(HistoryResult.Ok(Series(600, points)))
        assertNull(ok.trend24h(entity(Kind.LIGHT)))
        assertEquals(emptyList(), ok.asked)
        assertNull(FakeClient(HistoryResult.NotRecorded).trend24h(entity(Kind.SENSOR)))
        assertNull(FakeClient(HistoryResult.Unavailable("down")).trend24h(entity(Kind.SENSOR)))
        assertNull(FakeClient(HistoryResult.Ok(Series(600, points.take(1)))).trend24h(entity(Kind.SENSOR)))
    }
}
