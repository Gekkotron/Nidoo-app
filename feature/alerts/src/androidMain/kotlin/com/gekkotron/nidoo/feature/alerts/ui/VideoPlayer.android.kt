package com.gekkotron.nidoo.feature.alerts.ui

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import okio.Path

/** Media3 playback. The player pauses when the app stops and is released with the composable. */
@Composable
actual fun VideoPlayer(path: Path, modifier: Modifier) {
    val context = LocalContext.current
    val player = remember(path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(path.toFile())))
            prepare()
            playWhenReady = true
        }
    }
    PauseWhenStopped(player)
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player } },
        update = { it.player = player },
        modifier = modifier.fillMaxSize(),
    )
}

/** Stops a clip's audio from playing on once the app leaves the screen. */
@Composable
internal fun PauseWhenStopped(player: Player) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.playWhenReady = false }
}
