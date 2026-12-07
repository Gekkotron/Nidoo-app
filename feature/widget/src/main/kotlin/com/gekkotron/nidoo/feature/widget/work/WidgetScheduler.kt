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
import com.gekkotron.nidoo.feature.widget.SendLimits
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import kotlinx.coroutines.flow.first
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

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

    /**
     * Stores a backup of a tap's command: a job that sends it after [WorkManagerWidgetScheduler.TAP_BACKUP_DELAY], past the
     * whole direct try, unless [disarm]ed or [fire]d first. It survives the process being killed. It is queued like a
     * [send], so [hasQueuedSend] sees it and a later tap of its tile queues behind it. Returns its key.
     */
    suspend fun arm(id: String, command: WidgetCommand): String

    /** Drops a backup; returns once that is stored, so the command can be published without a second copy left on disk. */
    suspend fun disarm(key: String)

    /** Nothing went out: tile [id]'s backup runs now instead, as an expedited job, replacing the stored one. */
    suspend fun fire(id: String, command: WidgetCommand)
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
        workManager().enqueueUniqueWork(commandWork(id), ExistingWorkPolicy.APPEND_OR_REPLACE, commandRequest(id, command, code)).await()
    }

    override suspend fun hasQueuedSend(id: String): Boolean =
        workManager().getWorkInfosForUniqueWorkFlow(commandWork(id)).first().any { !it.state.isFinished }

    /**
     * Not expedited: an expedited job cannot be delayed. The delay is counted from the tap, as the worker's drop limit is,
     * so a backup run late after a process death is dropped like any other late command.
     *
     * In the tile's chain, so a tap made while it is stored queues behind it. A tap is only tried directly, and so only
     * armed, when its tile's chain is empty: the backup is then the whole chain.
     */
    override suspend fun arm(id: String, command: WidgetCommand): String {
        val request = OneTimeWorkRequestBuilder<WidgetCommandWorker>()
            .setInitialDelay(TAP_BACKUP_DELAY.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .setConstraints(network)
            .addTag(TAG_COMMAND)
            .setInputData(commandInput(id, command, code = null, enqueuedAt = now()))
            .build()
        workManager().enqueueUniqueWork(commandWork(id), ExistingWorkPolicy.APPEND_OR_REPLACE, request).await()
        return request.id.toString()
    }

    override suspend fun disarm(key: String) {
        workManager().cancelWorkById(UUID.fromString(key)).await()
    }

    /**
     * REPLACE swaps the stored backup for the expedited job in one step, so there is never zero or two; the job takes the
     * backup's place at the head of the tile's chain. WorkManager runs its operations one at a time in the order they
     * were asked, so a [disarm] asked earlier never cancels this one.
     */
    override suspend fun fire(id: String, command: WidgetCommand) {
        workManager().enqueueUniqueWork(commandWork(id), ExistingWorkPolicy.REPLACE, commandRequest(id, command, code = null)).await()
    }

    private fun commandRequest(id: String, command: WidgetCommand, code: String?) = OneTimeWorkRequestBuilder<WidgetCommandWorker>()
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .setConstraints(network)
        .addTag(TAG_COMMAND)
        .setInputData(commandInput(id, command, code, enqueuedAt = now()))
        .build()

    companion object {
        const val PERIODIC = "nidoo-widget-refresh"
        const val NOW = "nidoo-widget-refresh-now"
        const val TAG_COMMAND = "nidoo-widget-command"

        /**
         * Longer than a tap's whole direct try ([SendLimits.TAP]): the backup never runs while the try could still publish
         * or fire it. Shorter than the worker's drop limit ([WidgetCommandWorker.MAX_DELAY_MS]): it gets a chance to send.
         */
        val TAP_BACKUP_DELAY = 15.seconds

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
