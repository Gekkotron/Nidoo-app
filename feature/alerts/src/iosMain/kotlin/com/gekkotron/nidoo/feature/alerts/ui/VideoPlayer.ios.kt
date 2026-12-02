package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitViewController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import okio.Path
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVKit.AVPlayerViewController
import platform.Foundation.NSURL

/** AVPlayer in the system's player controls. It pauses when the app stops and lets go of the clip with the composable. */
@Composable
actual fun VideoPlayer(path: Path, modifier: Modifier) {
    val player = remember(path) { AVPlayer(uRL = NSURL.fileURLWithPath(path.toString())) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    DisposableEffect(player) {
        player.play()
        onDispose {
            player.pause()
            player.replaceCurrentItemWithPlayerItem(null)
        }
    }
    UIKitViewController(
        factory = { AVPlayerViewController().apply { this.player = player } },
        modifier = modifier.fillMaxSize(),
        update = { it.player = player },
    )
}
