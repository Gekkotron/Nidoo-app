package com.gekkotron.nidoo.alerts.reply

import com.gekkotron.nidoo.alerts.PushTopics
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.ProfileState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Publishes `{"id","action","install_id","ts"}` straight through the live transport (QoS 1, not retained: the
 * [publish] lambda's concern). The attempts run in [scope], so a caller that goes away does not cancel the reply, and
 * identical concurrent sends share one attempt run. `ts` is the tap time and stays the same across retries.
 */
class DirectAlertReplies(
    private val publish: suspend (topic: String, payload: ByteArray) -> Unit,
    private val states: Flow<ProfileState>,
    private val installId: suspend () -> String,
    private val scope: CoroutineScope,
    private val clock: () -> Instant = { Clock.System.now() },
    private val retryDelays: List<Duration> = listOf(2.seconds, 4.seconds),
    private val attemptTimeout: Duration = 10.seconds,
) : AlertReplies {
    private val mutex = Mutex()
    private val inFlight = mutableMapOf<String, Deferred<ReplyOutcome>>()

    override suspend fun send(alertId: String, actionId: String, label: String): ReplyOutcome {
        val key = "$alertId/$actionId"
        val ts = clock().epochSeconds
        val job = mutex.withLock {
            inFlight.getOrPut(key) {
                scope.async {
                    try {
                        try {
                            run(alertId, actionId, ts)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Whatever went wrong (install id, profile flow, ...), the contract is FAILED, never a throw.
                            ReplyOutcome.FAILED
                        }
                    } finally {
                        withContext(NonCancellable) { mutex.withLock { inFlight.remove(key) } }
                    }
                }
            }
        }
        return job.await()
    }

    private suspend fun run(alertId: String, actionId: String, ts: Long): ReplyOutcome {
        val state = states.first { it !is ProfileState.Loading }
        val profile = (state as? ProfileState.Ready)?.profile ?: return ReplyOutcome.FAILED
        when (profile) {
            ConnectionProfile.Demo -> return ReplyOutcome.SENT
            is ConnectionProfile.Direct -> Unit
        }
        val payload = buildJsonObject {
            put("id", alertId)
            put("action", actionId)
            put("install_id", installId())
            put("ts", ts)
        }.toString().encodeToByteArray()
        repeat(retryDelays.size + 1) { attempt ->
            if (attempt > 0) delay(retryDelays[attempt - 1])
            if (attemptOnce(payload)) return ReplyOutcome.SENT
        }
        return ReplyOutcome.FAILED
    }

    private suspend fun attemptOnce(payload: ByteArray): Boolean = try {
        withTimeoutOrNull(attemptTimeout) {
            publish(PushTopics.RESPONSES, payload)
            true
        } ?: false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
