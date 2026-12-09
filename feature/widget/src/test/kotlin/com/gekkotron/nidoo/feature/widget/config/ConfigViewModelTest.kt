package com.gekkotron.nidoo.feature.widget.config

import com.gekkotron.nidoo.feature.widget.CatalogResult
import com.gekkotron.nidoo.feature.widget.Failure
import com.gekkotron.nidoo.feature.widget.testing.FakeScheduler
import com.gekkotron.nidoo.feature.widget.testing.FakeWidgetEntities
import com.gekkotron.nidoo.feature.widget.testing.MemConfigs
import com.gekkotron.nidoo.feature.widget.model.WidgetConfig
import com.gekkotron.nidoo.model.AlarmMode
import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.Bindings
import com.gekkotron.nidoo.model.Capabilities
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.UiOverride
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConfigViewModelTest {
    private object B : Bindings

    private fun e(id: String, name: String, kind: Kind = Kind.SWITCH, area: String = "living", caps: Capabilities = Capabilities()) =
        Entity(id, null, name, kind, null, null, null, caps, B, area = area)

    private val areas = listOf(Area("living", "Living room"), Area("bed", "Bedroom"))
    private val alarm = e("al", "Alarm", Kind.ALARM_PANEL, caps = Capabilities(alarmModes = setOf(AlarmMode.HOME, AlarmMode.AWAY)))
    private val catalog = CatalogResult.Ok(listOf(e("b", "Bed lamp", area = "bed"), e("a", "Kettle"), alarm), areas)

    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun reset() = Dispatchers.resetMain()

    private fun vm(result: CatalogResult = catalog, configs: MemConfigs = MemConfigs(), scheduler: FakeScheduler = FakeScheduler()) =
        ConfigViewModel(1, FakeWidgetEntities(catalog = result), configs, scheduler, fitCount = 4)

    @Test
    fun rows_grouped_by_area_order_then_name_and_searchable() = runTest {
        val vm = vm()
        assertEquals(listOf("Alarm", "Kettle", "Bed lamp"), vm.state.value.rows.map { it.name })
        vm.search("lamp")
        assertEquals(listOf("Bed lamp"), vm.state.value.rows.map { it.name })
        vm.search("living")
        assertEquals(listOf("Alarm", "Kettle"), vm.state.value.rows.map { it.name })
    }

    @Test
    fun rows_that_share_a_name_say_what_tells_them_apart() = runTest {
        // A Zigbee2MQTT two-channel meter: every unnamed sensor is called after the device.
        fun meter(objectId: String, unit: String?) = Entity("m_$objectId", null, "powers/grid_solar", Kind.SENSOR, null, unit, null, Capabilities(), B, area = "living", objectId = objectId)
        val vm = vm(CatalogResult.Ok(listOf(meter("power_b", "W"), meter("energy_produced_a", "kWh"), meter("power_a", "W"), e("a", "Kettle")), areas))
        assertEquals(
            listOf("Kettle" to null, "powers/grid_solar" to "Energy produced a · kWh", "powers/grid_solar" to "Power a · W", "powers/grid_solar" to "Power b · W"),
            vm.state.value.rows.map { it.name to it.detail },
        )
        vm.search("power b")
        assertEquals(listOf("m_power_b"), vm.state.value.rows.map { it.id })
    }

    @Test
    fun the_nine_grid_solar_rows_each_have_their_own_second_line_never_a_bare_unit() = runTest {
        // The house's bidirectional meter: nine unnamed Zigbee2MQTT sensors, all called "powers/grid_solar".
        // The parser keeps each one's object id (DiscoveryParserTest); the energy flows carry no unit.
        val channels = listOf(
            "power_a" to "W", "power_b" to "W", "energy_a" to "kWh", "energy_b" to "kWh",
            "energy_produced_a" to "kWh", "energy_produced_b" to "kWh", "energy_flow_a" to null, "energy_flow_b" to null, "voltage" to "V",
        )
        val meters = channels.map { (objectId, unit) ->
            Entity("0xa4_${objectId}_zigbee2mqtt", null, "powers/grid_solar", Kind.SENSOR, null, unit, null, Capabilities(), B, area = "living", objectId = objectId)
        }
        val details = vm(CatalogResult.Ok(meters, areas)).state.value.rows.map { it.detail }
        assertEquals(
            listOf(
                "Energy a · kWh", "Energy b · kWh", "Energy flow a", "Energy flow b", "Energy produced a · kWh",
                "Energy produced b · kWh", "Power a · W", "Power b · W", "Voltage · V",
            ),
            details,
        )
        assertEquals(9, details.toSet().size)
        assertTrue(details.none { it == null || it in channels.mapNotNull { c -> c.second } })
    }

    @Test
    fun a_shared_name_with_nothing_to_tell_apart_has_no_detail() = runTest {
        val vm = vm(CatalogResult.Ok(listOf(e("a", "Lamp"), e("b", "Lamp")), areas))
        assertEquals(listOf(null, null), vm.state.value.rows.map { it.detail })
    }

    @Test
    fun hidden_and_folded_entities_are_not_offered() = runTest {
        val hidden = e("h", "Hidden").copy(ui = UiOverride(hidden = true))
        val folded = e("f", "Moving").copy(partOf = "a")
        val vm = vm(CatalogResult.Ok(listOf(e("a", "Kettle"), hidden, folded), areas))
        assertEquals(listOf("Kettle"), vm.state.value.rows.map { it.name })
    }

    @Test
    fun existing_config_is_preselected() = runTest {
        val configs = MemConfigs(mutableMapOf(1 to WidgetConfig(listOf("b", "a"), AlarmMode.HOME)))
        val vm = vm(configs = configs)
        assertEquals(listOf("b", "a"), vm.state.value.selected)
        assertEquals(AlarmMode.HOME, vm.state.value.armMode)
    }

    @Test
    fun selection_caps_at_eight() = runTest {
        val vm = vm(CatalogResult.Ok((1..10).map { e("e$it", "E$it") }, areas))
        (1..10).forEach { vm.toggle("e$it") }
        assertEquals(8, vm.state.value.selected.size)
        vm.toggle("e1")
        assertEquals(7, vm.state.value.selected.size)
    }

    @Test
    fun save_writes_config_schedules_and_refreshes() = runTest {
        val configs = MemConfigs()
        val scheduler = FakeScheduler()
        val vm = vm(configs = configs, scheduler = scheduler)
        vm.toggle("a")
        vm.toggle("al")
        vm.setArmMode(AlarmMode.AWAY)
        vm.move(1, 0)
        assertTrue(vm.save())
        assertEquals(WidgetConfig(listOf("al", "a"), AlarmMode.AWAY), configs.map[1])
        assertEquals(1, scheduler.periodic)
        assertEquals(1, scheduler.now)
    }

    @Test
    fun alarm_row_appears_only_when_an_alarm_is_selected() = runTest {
        val vm = vm()
        assertEquals(null, vm.state.value.alarmRow)
        vm.toggle("al")
        assertEquals("al", vm.state.value.alarmRow?.id)
    }

    @Test
    fun move_out_of_range_is_ignored() = runTest {
        val vm = vm()
        vm.toggle("a")
        vm.move(0, 5)
        assertEquals(listOf("a"), vm.state.value.selected)
    }

    @Test
    fun save_with_nothing_selected_is_refused() = runTest {
        assertFalse(vm().save())
    }

    @Test
    fun not_configured_and_offline_flags() = runTest {
        assertTrue(vm(CatalogResult.Failed(Failure.NOT_CONFIGURED)).state.value.notConfigured)
        assertTrue(vm(CatalogResult.Failed(Failure.OFFLINE)).state.value.offline)
        assertFalse(vm().state.value.loading)
    }
}
