package com.gekkotron.nidoo.alerts.sync

import com.gekkotron.nidoo.alerts.AlertParser
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.alerts.PushTopics
import com.gekkotron.nidoo.transport.MqttMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Catches the history up from the retained `nidoo/push/history` message; it never posts a notification (spec §6.2). */
class HistorySync(
    private val messages: Flow<MqttMessage>,
    private val repository: AlertRepository,
    private val log: (String) -> Unit = {},
) {
    private val _catchUp = MutableStateFlow(0)

    /** Alerts that arrived through history and have not been announced yet ("*n* alerts arrived while you were offline"). */
    val catchUp: StateFlow<Int> = _catchUp.asStateFlow()

    // One lock for the gate and the writes: forget() waits for a message in progress, and a later one sees it closed.
    private val lock = Mutex()
    private var active = true

    /**
     * Opens or closes the gate. Closed, [handle] drops every message: the previous house's retained history
     * can still arrive after "Set up again", and must not refill the alerts.
     */
    suspend fun setActive(active: Boolean) {
        lock.withLock { this.active = active }
    }

    /** "Set up again": closes the gate, then empties the history and the counter. Only the next [setActive] reopens it. */
    suspend fun forget() {
        lock.withLock {
            active = false
            repository.reset()
            _catchUp.value = 0
        }
    }

    fun acknowledge() {
        _catchUp.value = 0
    }

    /** Subscribes before returning, so a retained message that arrives at once is not missed. */
    fun start(scope: CoroutineScope): Job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        messages.filter { it.topic == PushTopics.HISTORY }.collect { message ->
            try {
                handle(message.payloadString(), message.retained)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A Room failure on one message must not end the collector; only the class is logged.
                log("history sync failed: ${e::class.simpleName}")
            }
        }
    }

    /**
     * Applies one history message. Missing alerts are always stored, but only a [retained] delivery (the broker
     * replaying history after a (re)subscribe) counts as "arrived while you were offline"; a live republish
     * does not. Returns how many alerts were counted.
     */
    suspend fun handle(payload: String, retained: Boolean = true): Int = lock.withLock {
        if (!active) return@withLock 0
        apply(payload, retained)
    }

    private suspend fun apply(payload: String, retained: Boolean): Int {
        val alerts = AlertParser.parseHistory(payload) ?: run {
            log("the history message is not a JSON array")
            return 0
        }
        var added = 0
        for (alert in alerts) {
            // No title: a cancel the hub's push service stored on its own. It resolves what we have; it is never a row.
            if (alert.title.isNotBlank() && repository.insertIfMissing(alert)) added++
            if (alert.resolved) repository.markResolved(alert.id)
        }
        if (!retained) return 0
        if (added > 0) _catchUp.update { it + added }
        return added
    }
}
