package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import okio.Path

/**
 * Inline playback of a downloaded clip (push alerts spec §6.3): Media3 on Android, AVPlayer on iOS. It plays on open,
 * pauses when the app stops and is released with the composable.
 */
@Composable
expect fun VideoPlayer(path: Path, modifier: Modifier = Modifier)
