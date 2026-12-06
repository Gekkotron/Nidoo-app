package com.gekkotron.nidoo.feature.widget.work

import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** When the widget refreshes and sends (widgets spec §3.2). */
interface WidgetScheduler {
    fun ensurePeriodic()

    fun cancelPeriodic()

    fun refreshNow()

    /**
     * Queues a command for the background job. Commands for one tile run one after the other, in the order they were
     * queued. Returns once the command is stored, so [hasQueuedSend] sees it straight away.
     */
    suspend fun send(id: String, command: WidgetCommand, code: String?)

    /** Whether a command queued for tile [id] has not finished yet: a later tap must queue behind it, not overtake it. */
    suspend fun hasQueuedSend(id: String): Boolean
}

/** [workManager] stays last so callers can pass it as a trailing lambda. */
class WorkManagerWidgetScheduler(
    private val now: () -> Long = System::currentTimeMillis,
    private val workManager: () -> WorkManager,
) : WidgetScheduler {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** KEEP: placing or reconfiguring a widget must not restart the 15-minute period. */
    override fun ensurePeriodic() {
        val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES).setConstraints(network).build()
        workManager().enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    override fun cancelPeriodic() {
        workManager().cancelUniqueWork(PERIODIC)
    }

    override fun refreshNow() {
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setConstraints(network).build()
        workManager().enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * Expedited. The code (if any) stays in [CodeVault]; the work input, which WorkManager keeps on disk, holds a token.
     * Network-constrained: a background job that declares no network constraint may be denied network access by recent
     * Android versions, so the command never reached the house. The worker drops a command that waited too long.
     *
     * One chain per tile ([commandWork]): a command waits for the earlier ones of its tile, so they reach the house in
     * tap order. APPEND_OR_REPLACE, not APPEND: a chain that ended failed or cancelled must not fail the next command.
     */
    override suspend fun send(id: String, command: WidgetCommand, code: String?) {
        val request = OneTimeWorkRequestBuilder<WidgetCommandWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(network)
            .addTag(TAG_COMMAND)
            .setInputData(commandInput(id, command, code, enqueuedAt = now()))
            .build()
        workManager().enqueueUniqueWork(commandWork(id), ExistingWorkPolicy.APPEND_OR_REPLACE, request).await()
    }

    override suspend fun hasQueuedSend(id: String): Boolean =
        workManager().getWorkInfosForUniqueWorkFlow(commandWork(id)).first().any { !it.state.isFinished }

    companion object {
        const val PERIODIC = "nidoo-widget-refresh"
        const val NOW = "nidoo-widget-refresh-now"
        const val TAG_COMMAND = "nidoo-widget-command"

        /** The unique work holding tile [id]'s chain of commands. */
        fun commandWork(id: String): String = "$TAG_COMMAND-$id"

        fun commandInput(id: String, command: WidgetCommand, code: String?, enqueuedAt: Long? = null): Data = workDataOf(
            WidgetCommandWorker.KEY_ID to id,
            WidgetCommandWorker.KEY_COMMAND to command.encode(),
            WidgetCommandWorker.KEY_CODE_TOKEN to code?.let(CodeVault::put),
            WidgetCommandWorker.KEY_ENQUEUED_AT to enqueuedAt,
        )
    }
}
