package com.gekkotron.nidoo.feature.home.presentation

import com.gekkotron.nidoo.feature.home.hubGroupCard
import com.gekkotron.nidoo.feature.home.testEntity
import com.gekkotron.nidoo.model.Capabilities
import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.UiOverride
import org.junit.Test
import kotlin.test.assertEquals

class GroupCommandsTest {
    private val covers = hubGroupCard(
        testEntity("a", Kind.COVER, area = "living"),
        testEntity("b", Kind.COVER, area = "living"),
        kind = Kind.COVER,
    )

    @Test
    fun `a hub group routes every command to the group entity, hub fans out`() {
        assertEquals(listOf("group_g"), GroupCommands.targets(covers))
    }

    @Test
    fun `toggle is absolute, so Retry repeats the intent`() {
        assertEquals(Command.TurnOn(), GroupCommands.toggle(covers.copy(on = false)))
        assertEquals(Command.TurnOff, GroupCommands.toggle(covers.copy(on = true)))
    }

    @Test
    fun `turning a light group on uses its on effect and preset`() {
        val lights = hubGroupCard(
            testEntity("a", Kind.LIGHT, area = "living"),
            kind = Kind.LIGHT,
            capabilities = Capabilities(brightness = true, effects = listOf("solid")),
        ).copy(on = false, ui = UiOverride(lightOnEffect = "solid"))
        assertEquals(Command.TurnOn(effect = "solid"), GroupCommands.toggle(lights))
        assertEquals(Command.TurnOff, GroupCommands.toggle(lights.copy(on = true)))
    }
}
