package com.gekkotron.nidoo.feature.widget.work

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.gekkotron.nidoo.feature.widget.R
import com.gekkotron.nidoo.feature.widget.WidgetRefresher
import com.gekkotron.nidoo.feature.widget.model.TileSnapshot
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand

class WidgetRefreshWorker(context: Context, params: WorkerParameters, private val refresher: WidgetRefresher) : CoroutineWorker(context, params) {
    /**
     * Success even when the house is unreachable: that is shown in the footer, and the next period retries (no retry
     * storm). Only a refresh that a tap took over is retried, since it never got to run.
     */
    override suspend fun doWork(): Result = if (refresher.refresh()) Result.success() else Result.retry()
}

class WidgetCommandWorker(
    context: Context,
    params: WorkerParameters,
    private val refresher: WidgetRefresher,
    private val now: () -> Long = System::currentTimeMillis,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.failure()
        val command = inputData.getString(KEY_COMMAND)?.let(WidgetCommand::decode) ?: return Result.failure()
        val token = inputData.getString(KEY_CODE_TOKEN)
        // Held back (no network, out of quota) past the point the tile shows it failed: a light switching minutes after
        // the tap would surprise more than help.
        val enqueuedAt = inputData.getLong(KEY_ENQUEUED_AT, 0L).takeIf { it > 0L }
        if (enqueuedAt != null && now() - enqueuedAt > MAX_DELAY_MS) {
            token?.let(CodeVault::take)
            refresher.fail(id)
            return Result.success()
        }
        if (token == null) {
            refresher.send(id, command, code = null)
            return Result.success()
        }
        // Never send a coded command without its code: after a process death the vault is empty.
        val code = CodeVault.take(token)
        if (code == null) refresher.fail(id) else refresher.send(id, command, code)
        return Result.success()
    }

    /** Android 9 to 11 run expedited work as a foreground service and need something to show. */
    override suspend fun getForegroundInfo(): ForegroundInfo = ForegroundInfo(
        NOTIFICATION_ID,
        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_switch)
            .setContentTitle(applicationContext.getString(R.string.widget_sending))
            .setOngoing(true)
            .setSilent(true)
            .build(),
    )

    companion object {
        const val KEY_ID = "id"
        const val KEY_COMMAND = "command"
        const val KEY_CODE_TOKEN = "code_token"
        const val KEY_ENQUEUED_AT = "enqueued_at"

        /** Matches the tile's own pending limit (`TileSnapshot.PENDING_LIMIT_MS`). */
        const val MAX_DELAY_MS = TileSnapshot.PENDING_LIMIT_MS
        private const val NOTIFICATION_ID = 0x0D1C

        /** `AlertChannels.channelId(AlertChannel.SYSTEM)` (`:core:push`), created at app start; a literal keeps this module off `:core:push`. */
        const val CHANNEL_ID = "system_chime"
    }
}

/** Builds the widget workers; the app chains it after the push factory in a `DelegatingWorkerFactory`. */
class WidgetWorkerFactory(private val refresher: () -> WidgetRefresher) : WorkerFactory() {
    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
        when (workerClassName) {
            WidgetRefreshWorker::class.java.name -> WidgetRefreshWorker(appContext, workerParameters, refresher())
            WidgetCommandWorker::class.java.name -> WidgetCommandWorker(appContext, workerParameters, refresher())
            else -> null
        }
}
