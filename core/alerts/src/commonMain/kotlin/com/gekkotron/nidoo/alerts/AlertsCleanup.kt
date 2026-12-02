package com.gekkotron.nidoo.alerts

import com.gekkotron.nidoo.alerts.media.AlertImageCache
import com.gekkotron.nidoo.alerts.media.VideoCache
import com.gekkotron.nidoo.alerts.sync.HistorySync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/**
 * What "Set up again" forgets about alerts: the history (behind the sync's gate, so a late history message cannot
 * refill it), the cached images and the cached clips. Each step is best effort.
 */
open class AlertsCleanup(
    private val history: HistorySync,
    private val images: AlertImageCache,
    private val videos: VideoCache,
) {
    open suspend fun run() {
        step { history.forget() }
        step { withContext(Dispatchers.IO) { images.clear() } }
        step { withContext(Dispatchers.IO) { videos.clear() } }
    }

    private suspend fun step(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort by design: whatever fails, the next step still runs.
        }
    }
}
