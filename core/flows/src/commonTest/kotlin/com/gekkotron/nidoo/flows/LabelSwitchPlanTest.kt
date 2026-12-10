package com.gekkotron.nidoo.flows

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LabelSwitchPlanTest {
    private val catalog = FlowLabelCatalog(
        labels = listOf(
            FlowLabel("winter", "Winter", "blue", "season"),
            FlowLabel("summer", "Summer", "amber", "season"),
            FlowLabel("holidays", "Holidays", "green"),
        ),
        choices = listOf(FlowChoice("season", "Season", "winter")),
    )

    private fun flow(id: String, enabled: Boolean, vararg labels: String) = FlowDto(id, id, enabled = enabled, labels = labels.toList())

    private val flows = listOf(
        flow("heat", true, "winter"),
        flow("heat2", false, "winter"),
        flow("cool", false, "summer"),
        flow("cool2", true, "summer"),
        flow("both", false, "winter", "summer"),
        flow("plain", true),
        flow("away", false, "holidays"),
    )

    @Test
    fun `pick turns the label's flows on and the choice's other flows off - then makes it current`() {
        val plan = planLabelSwitch(flows, catalog, "summer", LabelAction.Pick)!!
        assertEquals(listOf("cool", "both"), plan.enabled)
        assertEquals(listOf("heat"), plan.disabled)
        assertEquals("summer", plan.catalog.choices.single().current)
    }

    @Test
    fun `on and off switch every flow carrying the label and leave the catalog alone`() {
        val on = planLabelSwitch(flows, catalog, "holidays", LabelAction.On)!!
        assertEquals(listOf("away"), on.enabled)
        assertEquals(emptyList(), on.disabled)
        assertEquals(catalog, on.catalog)
        val off = planLabelSwitch(flows, catalog, "winter", LabelAction.Off)!!
        assertEquals(listOf("heat"), off.disabled)
        assertEquals(emptyList(), off.enabled)
    }

    @Test
    fun `an unknown label or a pick the label does not allow is refused`() {
        assertNull(planLabelSwitch(flows, catalog, "nope", LabelAction.On))
        assertNull(planLabelSwitch(flows, catalog, "holidays", LabelAction.Pick))
    }
}
