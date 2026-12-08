package com.gekkotron.nidoo.feature.home.presentation

import com.gekkotron.nidoo.feature.home.FakeEntitySource
import com.gekkotron.nidoo.feature.home.testEntity
import com.gekkotron.nidoo.feature.home.SeriesHistoryClient
import com.gekkotron.nidoo.history.HistoryPoint
import com.gekkotron.nidoo.history.HistoryTrend
import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.UiOverride
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class CustomizeViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val source = FakeEntitySource().apply {
        entities.value = mapOf("door" to testEntity("door", Kind.BINARY_SENSOR, "Front door", area = "kitchen", deviceClass = "door"))
        areas.value = listOf(Area("kitchen", "Kitchen"))
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a device Home does not show is ready to customise, an unknown one is gone`() = runTest(dispatcher) {
        val vm = CustomizeViewModel(source, LabelText { null })
        assertEquals("Front door", assertIs<CustomizeLoad.Ready>(vm.load("door").first()).card.name)
        assertEquals(listOf(Area("kitchen", "Kitchen")), assertIs<CustomizeLoad.Ready>(vm.load("door").first()).rooms)
        assertEquals(CustomizeLoad.Gone, vm.load("nope").first())
    }

    @Test
    fun `nothing is decided before the entities arrive`() = runTest(dispatcher) {
        source.entities.value = emptyMap()
        val vm = CustomizeViewModel(source, LabelText { null })
        assertEquals(CustomizeLoad.Loading, vm.load("door").first())
    }

    @Test
    fun `save writes the override, and a failure is reported`() = runTest(dispatcher) {
        val vm = CustomizeViewModel(source, LabelText { null })
        var failures = 0
        vm.save("door", emptyList(), UiOverride(name = "Entrance")) { failures++ }
        assertEquals(UiOverride(name = "Entrance"), source.overrides["door"])
        source.failWrites = true
        vm.save("door", emptyList(), UiOverride(name = "Hall")) { failures++ }
        assertEquals(1, failures)
    }

    @Test
    fun `send forwards the command to the source`(): Unit = runTest(dispatcher) {
        val vm = CustomizeViewModel(source, LabelText { null })
        vm.send("door", com.gekkotron.nidoo.model.Command.Press)
        assertEquals(listOf<Pair<String, com.gekkotron.nidoo.model.Command>>("door" to com.gekkotron.nidoo.model.Command.Press), source.sent)
    }

    @Test
    fun `trend gives the device's last 24 hours as steps for a door`() = runTest(dispatcher) {
        val history = SeriesHistoryClient(listOf(HistoryPoint(0, 0.2, 0.0, 1.0), HistoryPoint(600, 0.0, 0.0, 0.0)))
        val vm = CustomizeViewModel(source, LabelText { null }, history)
        assertEquals(HistoryTrend(listOf(1.0, 0.0), step = true), vm.trend("door"))
        assertEquals(null, vm.trend("nope"))
    }
}
