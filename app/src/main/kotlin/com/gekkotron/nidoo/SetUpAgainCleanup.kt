package com.gekkotron.nidoo

import com.gekkotron.nidoo.alerts.AlertsCleanup
import com.gekkotron.nidoo.push.PushRegistrar
import com.gekkotron.nidoo.push.ReplyQueue
import kotlinx.coroutines.CancellationException

/**
 * Everything push- and widget-related that "Set up again" forgets, before the profile is wiped (push alerts spec §5.4, §6.3).
 * Each step is best effort: whatever fails, the next one still runs and the caller still resets the profile.
 */
class SetUpAgainCleanup(
    private val registrar: PushRegistrar,
    private val replies: ReplyQueue,
    private val alerts: AlertsCleanup,
    /** Clears the widgets' display data and redraws them; their config is kept (widgets spec §4). */
    private val resetWidgets: suspend () -> Unit = {},
    private val dismissNotifications: () -> Unit,
) {
    suspend fun run() {
        // First: the unregister needs the install id and the token topic of the profile that is about to go.
        step { registrar.unregister() }
        step { replies.cancelAll() }
        step { dismissNotifications() }
        step { alerts.run() }
        step { resetWidgets() }
    }

    private suspend fun step(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort by design: see the class comment.
        }
    }
}
