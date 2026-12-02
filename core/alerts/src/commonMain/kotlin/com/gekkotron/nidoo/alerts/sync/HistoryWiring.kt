package com.gekkotron.nidoo.alerts.sync

import com.gekkotron.nidoo.alerts.PushTopics
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.ProfileState
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The history topic is subscribed while a real (direct) profile is live; the demo has no push service (spec §6.2, §7.6). */
internal fun historyFilters(state: ProfileState): Set<String> =
    if ((state as? ProfileState.Ready)?.profile is ConnectionProfile.Direct) setOf(PushTopics.HISTORY) else emptySet()

/**
 * Gate invariant: the gate reopens only when the filters change ([distinctUntilChanged]), i.e. on a move into a
 * Ready direct profile from a state without the history topic. It relies on "Set up again" passing through a
 * non-direct state (None) before the next profile, which onboarding guarantees.
 */
class HistoryWiring(
    private val states: Flow<ProfileState>,
    private val setExtra: suspend (Set<String>) -> Unit,
    private val sync: HistorySync,
    private val scope: CoroutineScope,
    /** Called before [setExtra], so the gate is open when the first retained message arrives. */
    private val setActive: suspend (Boolean) -> Unit = sync::setActive,
) {
    private val started = atomic(false)

    /** Idempotent: only the first call wires anything. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        sync.start(scope)
        scope.launch { states.map(::historyFilters).distinctUntilChanged().collect {
            setActive(it.isNotEmpty())
            setExtra(it)
        } }
    }
}
