package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.runtime.Composable
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.feature.alerts.resources.*
import org.jetbrains.compose.resources.stringResource

/** The channel's name, the same words Android's notification channels use (`:core:push`'s `push_channel_*`). */
@Composable
fun channelName(channel: AlertChannel): String = stringResource(
    when (channel) {
        AlertChannel.ALARM -> Res.string.alerts_channel_alarm
        AlertChannel.SECURITY -> Res.string.alerts_channel_security
        AlertChannel.CAMERA -> Res.string.alerts_channel_camera
        AlertChannel.ENERGY -> Res.string.alerts_channel_energy
        AlertChannel.CLIMATE -> Res.string.alerts_channel_climate
        AlertChannel.SYSTEM -> Res.string.alerts_channel_system
        AlertChannel.MISC -> Res.string.alerts_channel_misc
    },
)
