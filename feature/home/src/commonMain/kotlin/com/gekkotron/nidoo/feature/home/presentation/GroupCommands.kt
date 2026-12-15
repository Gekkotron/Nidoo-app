package com.gekkotron.nidoo.feature.home.presentation

import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.lightOnCommand

/** Where a command to a hub group goes (hub cover groups spec §2.4). */
object GroupCommands {
    /** The hub owns fanout: one command to the group entity. */
    fun targets(group: CardUi): List<String> = listOf(group.id)

    /** Absolute, so Retry repeats the intent instead of flipping it back. A light group turns on with its saved on-state. */
    fun toggle(group: CardUi): Command = when {
        group.on -> Command.TurnOff
        group.kind == Kind.LIGHT -> lightOnCommand(group.ui, group.capabilities)
        else -> Command.TurnOn()
    }
}
