package com.gekkotron.nidoo.model

import kotlin.test.Test
import kotlin.test.assertEquals

class LightOnCommandTest {
    private val led = Capabilities(brightness = true, colorModes = setOf("xy"), effects = listOf("solid", "breathe"))

    @Test
    fun noPresetAndNoEffectIsABareOn() {
        assertEquals(Command.TurnOn(), lightOnCommand(UiOverride(), led))
    }

    @Test
    fun aPresetSendsItsColourAndBrightness() {
        assertEquals(Command.TurnOn(brightness = 200, color = Hs(30.0, 0.3)), lightOnCommand(UiOverride(lightOnPreset = "warm"), led))
    }

    @Test
    fun aCustomBrightnessReplacesThePresets() {
        val ui = UiOverride(lightOnPreset = "warm", lightOnBrightness = 90)
        assertEquals(Command.TurnOn(brightness = 90, color = Hs(30.0, 0.3)), lightOnCommand(ui, led))
    }

    @Test
    fun anEffectAloneTurnsOnWithThatEffect() {
        assertEquals(Command.TurnOn(effect = "solid"), lightOnCommand(UiOverride(lightOnEffect = "solid"), led))
    }

    @Test
    fun anEffectComesWithThePreset() {
        val ui = UiOverride(lightOnPreset = "red", lightOnEffect = "solid")
        assertEquals(Command.TurnOn(brightness = 255, color = Hs(0.0, 1.0), effect = "solid"), lightOnCommand(ui, led))
    }

    @Test
    fun anEffectTheLightNoLongerListsIsNotSent() {
        assertEquals(Command.TurnOn(), lightOnCommand(UiOverride(lightOnEffect = "rainbow"), led))
        assertEquals(Command.TurnOn(), lightOnCommand(UiOverride(lightOnEffect = "solid"), Capabilities()))
    }

    @Test
    fun aLightWithoutColourOrBrightnessDropsThosePartsOfThePreset() {
        val ui = UiOverride(lightOnPreset = "warm", lightOnEffect = "solid")
        assertEquals(Command.TurnOn(effect = "solid"), lightOnCommand(ui, Capabilities(effects = listOf("solid"))))
    }

    @Test
    fun theEffectRoundTripsThroughTheRetainedJson() {
        val ui = UiOverride(lightOnEffect = "solid")
        assertEquals(ui, UiOverrides.decode(UiOverrides.encode(ui)))
        assertEquals(null, UiOverrides.decode("{}")?.lightOnEffect)
    }
}
