package com.gekkotron.nidoo.shared

/**
 * What finishing the notification step also does, after the step is cleared (Android: register for push, even when the
 * write failed). Each platform graph binds one; iOS and the shared test graphs bind a no-op.
 */
fun interface NotificationStepHook {
    suspend fun run()
}
