package com.gekkotron.nidoo.shared

/**
 * What "Set up again" wipes besides the profile, while it is still there (iOS: the alert history). Each platform graph
 * binds one; the shared test graphs bind a no-op.
 */
fun interface SetUpAgainHook {
    suspend fun run()
}
