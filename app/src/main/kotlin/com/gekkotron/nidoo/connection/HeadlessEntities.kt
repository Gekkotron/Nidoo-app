package com.gekkotron.nidoo.connection

import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.EntityCache
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.data.RoutePreference
import com.gekkotron.nidoo.data.effectiveHistoryUrl
import com.gekkotron.nidoo.feature.widget.CatalogResult
import com.gekkotron.nidoo.feature.widget.Failure
import com.gekkotron.nidoo.feature.widget.RefreshResult
import com.gekkotron.nidoo.feature.widget.SendLimits
import com.gekkotron.nidoo.feature.widget.SendResult
import com.gekkotron.nidoo.feature.widget.WidgetEntities
import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.CommandResult
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.EntityState
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.StateValue
import com.gekkotron.nidoo.model.lightOnCommand
import com.gekkotron.nidoo.source.EntitySource
import com.gekkotron.nidoo.source.MqttDiscoverySource
import com.gekkotron.nidoo.transport.LinkState
import com.gekkotron.nidoo.transport.ManagedTransport
import com.gekkotron.nidoo.transport.MqttTransport
import com.gekkotron.nidoo.transport.TransportSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The widget's door to the house (widgets spec §3.3): the live source when the app is connected, otherwise a short
 * session (its own transport and a fresh discovery source restored from the cache) that is always closed before returning.
 */
class HeadlessEntities(
    /** The first non-Loading profile state. */
    private val profile: suspend () -> ProfileState,
    private val route: () -> RoutePreference,
    private val installId: suspend () -> String,
    /** The foreground source when the app's transport is connected, else null. */
    private val live: () -> EntitySource?,
    private val foreground: () -> Boolean,
    private val cache: EntityCache,
    private val transports: (TransportSpec, CoroutineScope) -> ManagedTransport,
    private val sources: (MqttTransport, CoroutineScope, String) -> MqttDiscoverySource =
        { transport, scope, prefix -> MqttDiscoverySource(transport, scope, prefix = prefix) },
    private val connectBudget: Duration = 10.seconds,
    private val waitBudget: Duration = 8.seconds,
    /** Settling needs live traffic then a 2 s quiet window that each new replayed topic restarts: about 4 s on a small house. */
    private val settleBudget: Duration = 6.seconds,
    private val confirmBudget: Duration = 7.seconds,
    /** How long a bare light "on" waits for the light's saved on-state when the cache did not hold the light. */
    private val overrideBudget: Duration = 1.seconds,
    /** The most closing a session's connection may take; past it the connection is abandoned. Part of a limited send's total. */
    private val closeBudget: Duration = 1.seconds,
    /** Step timings of a send, for reading the lag off a phone's log. */
    private val log: (String) -> Unit = {},
    private val context: CoroutineContext = Dispatchers.IO,
) : WidgetEntities {
    private val mutex = Mutex()

    /** The headless refreshes under way or queued for the session: a send takes them all over rather than wait behind them. */
    private val refreshing: MutableSet<Refresh> = ConcurrentHashMap.newKeySet()

    /** A refresh a send may take over. Only a takeover makes the refresh report [RefreshResult.Preempted]. */
    private class Refresh(private val job: Job) {
        private val taken = AtomicBoolean(false)
        val takenOver: Boolean get() = taken.get()

        fun takeOver() {
            taken.set(true) // set before the cancel, so the refresh reads it once its await throws
            job.cancel()
        }
    }

    /** A limited send, until the publish is claimed, can still be given up; once claimed it went out and is never sent again. */
    private enum class Phase { WAITING, SENDING, ABANDONED }

    private sealed interface Session<out T> {
        data class Ok<T>(val value: T) : Session<T>

        data class Failed(val reason: Failure) : Session<Nothing>
    }

    override suspend fun refresh(ids: Set<String>): RefreshResult {
        live()?.let { source ->
            // Just connected (or still restoring the cache), the live source may not list the whole house yet.
            val complete = (source as? MqttDiscoverySource)?.hasSettled?.value ?: true
            return RefreshResult.Ok(source.entities.value, source.states().first(), complete, historyEnabled(readyProfile()), areas = source.areas.value)
        }
        val session = coroutineScope {
            val job = async {
                session(save = true) { source, history, _ ->
                    awaitLiveOrSettled(source, ids)
                    withTimeoutOrNull(settleBudget) { source.hasSettled.first { it } }
                    val states = source.states().first()
                    fun EntityState.isLive() = !stale && lastUpdate != null
                    val live = ids.count { states[it]?.isLive() == true }
                    // The whole house too: a session that hears no state topic at all shows up as 0 here.
                    log("widget refresh: $live/${ids.size} live, settled ${source.hasSettled.value}, house ${states.values.count { it.isLive() }}/${states.size} live")
                    RefreshResult.Ok(source.entities.value, states, complete = source.hasSettled.value, historyEnabled = history, areas = source.areas.value)
                }
            }
            val refresh = Refresh(job)
            refreshing += refresh
            try {
                job.await()
            } catch (e: CancellationException) {
                // Our own caller cancelled: pass it on. A send's takeover is Preempted; any other cancellation is a failure.
                currentCoroutineContext().ensureActive()
                if (refresh.takenOver) null else Session.Failed(Failure.OFFLINE)
            } finally {
                refreshing -= refresh
            }
        } ?: return RefreshResult.Preempted
        return when (session) {
            is Session.Ok -> session.value
            is Session.Failed -> RefreshResult.Failed(session.reason)
        }
    }

    override suspend fun send(id: String, command: Command, limits: SendLimits?, beforePublish: suspend () -> Unit): SendResult {
        val started = TimeSource.Monotonic.markNow()
        if (limits == null) {
            val unlimited: suspend () -> Boolean = {
                beforePublish()
                true
            }
            live()?.let { return sendOn(it, id, command, historyEnabled(readyProfile()), unlimited) }
            return headlessSend(id, command, started, unlimited).toResult { SendResult.Failed(it) }
        }
        // Waiting ends a close budget early, so giving up (which joins the session's bounded close) still ends by the total.
        require(limits.total >= closeBudget) { "a send's total ($limits) must leave room to close ($closeBudget)" }
        return coroutineScope {
            val phase = AtomicReference(Phase.WAITING)
            val claimed = CompletableDeferred<Unit>()
            // The hook goes first: a give-up while it runs leaves the claim refused, so "not sent" stays true.
            val claim: suspend () -> Boolean = {
                beforePublish()
                phase.compareAndSet(Phase.WAITING, Phase.SENDING).also { if (it) claimed.complete(Unit) }
            }
            val work = async {
                live()?.let { Session.Ok(sendOn(it, id, command, historyEnabled(readyProfile()), claim)) }
                    ?: headlessSend(id, command, started, claim)
            }
            // Gives the send up unless its publish was already claimed. Nothing went out before the claim, so giving up
            // then is safe and the caller may send again; after it, the command is out and must never be sent twice.
            fun wentOut(): Boolean {
                phase.compareAndSet(Phase.WAITING, Phase.ABANDONED)
                return phase.get() == Phase.SENDING
            }
            val finished = withTimeoutOrNull(limits.total - closeBudget) {
                val early = withTimeoutOrNull(limits.sendBy) {
                    select {
                        work.onJoin { }
                        claimed.onAwait { }
                    }
                }
                if (early == null && !wentOut()) null else work.await()
            }
            if (finished == null) {
                val sent = wentOut()
                work.cancelAndJoin()
                log("widget send $id: ${if (sent) "sent, unconfirmed" else "not sent"} +${started.ms()}ms")
                return@coroutineScope if (sent) SendResult.Sent else SendResult.NotSent
            }
            // Offline before the publish is "not sent"; after it, the command went out and only its answer is missing.
            finished.toResult { if (it == Failure.OFFLINE) (if (wentOut()) SendResult.NotConfirmed else SendResult.NotSent) else SendResult.Failed(it) }
        }
    }

    /** One short session that sends; [claim] is asked just before the publish and may refuse it. */
    private suspend fun headlessSend(id: String, command: Command, started: TimeMark, claim: suspend () -> Boolean): Session<SendResult> {
        // A tap never waits behind a refresh: the refresh gives the session up and is run again later.
        refreshing.forEach { it.takeOver() }
        return session(save = true) { source, history, cached ->
            log("widget send $id: connected +${started.ms()}ms")
            if (withTimeoutOrNull(waitBudget) { source.entities.first { id in it } } == null) return@session SendResult.NotConfirmed
            // An entity with an availability topic is unavailable until that topic is heard (Zigbee2MQTT: the retained
            // bridge/state, replayed just after connecting). Sent before it, the source refuses it and nothing goes out.
            withTimeoutOrNull(waitBudget) {
                combine(source.states(), source.hasSettled) { states, settled -> settled || states[id]?.available == true }.first { it }
            }
            if (id !in cached) awaitSavedOnState(source, id, command, started)
            // Sent at once, not after discovery settles (seconds on a house whose states are not retained): listening
            // first is enough, since the store never takes a late retained replay of the old value as the answer.
            source.subscribeStatesNow()
            sendOn(source, id, command, history, claim) { log("widget send $id: published +${started.ms()}ms") }
                .also { log("widget send $id: ${it::class.simpleName} +${started.ms()}ms") }
        }
    }

    private fun Session<SendResult>.toResult(onFailure: (Failure) -> SendResult): SendResult = when (this) {
        is Session.Ok -> value
        is Session.Failed -> onFailure(reason)
    }

    private fun TimeMark.ms(): Long = elapsedNow().inWholeMilliseconds

    override suspend fun catalog(): CatalogResult {
        live()?.let { return CatalogResult.Ok(it.entities.value.values.toList(), it.areas.value) }
        // Offline is fine here: the cache restored into the source still lists the house (spec §2.1).
        val session = session(save = false, allowOffline = true) { source, _, _ ->
            withTimeoutOrNull(waitBudget) { source.hasSettled.first { it } }
            CatalogResult.Ok(source.entities.value.values.toList(), source.areas.value)
        }
        return when (session) {
            is Session.Ok -> session.value
            is Session.Failed -> CatalogResult.Failed(session.reason)
        }
    }

    /**
     * Until every id has a live state or discovery settled, whichever comes first, within [waitBudget]. A settled source
     * has seen the broker's retained replay end, so a state topic the broker does not retain (Zigbee2MQTT's default)
     * costs about one quiet window instead of the whole budget, and no late replay can "confirm" a command.
     */
    private suspend fun awaitLiveOrSettled(source: MqttDiscoverySource, ids: Set<String>) {
        withTimeoutOrNull(waitBudget) {
            combine(source.states(), source.hasSettled) { states, settled ->
                settled || ids.all { id -> states[id]?.let { !it.stale && it.lastUpdate != null } == true }
            }.first { it }
        }
    }

    /**
     * A bare light "on" is built from the light's saved on-state, its retained `nidoo/ui/<id>` override: a topic of its
     * own, which the broker does not promise to replay before the config. A light the cache held already has it (or
     * has nothing saved); one it did not hold waits up to [overrideBudget] for the override to say how to turn on, or
     * for discovery to settle (nothing is saved). Past the budget it goes out as it is.
     */
    private suspend fun awaitSavedOnState(source: MqttDiscoverySource, id: String, command: Command, started: TimeMark) {
        if (command != Command.TurnOn() || source.entities.value[id]?.kind != Kind.LIGHT) return
        val known = withTimeoutOrNull(overrideBudget) {
            combine(source.entities, source.hasSettled) { entities, settled -> settled || asTileWould(entities[id], command) != command }
                .first { it }
        }
        log("widget send $id: saved on-state ${if (known == null) "not heard" else "known"} +${started.ms()}ms")
    }

    /**
     * A bare "on" from a widget tile or a device control turns a light on the way its Home tile would: with its saved
     * on-state (colour, brightness, effect). Any other command, or a light with nothing saved, goes out as it is.
     */
    private fun asTileWould(entity: Entity?, command: Command): Command =
        if (command == Command.TurnOn() && entity?.kind == Kind.LIGHT) lightOnCommand(entity.ui, entity.capabilities) else command

    /** Sends, then waits for the tracker to confirm (a state echo) or to report a failure. */
    private suspend fun sendOn(
        source: EntitySource,
        id: String,
        command: Command,
        history: Boolean,
        claim: suspend () -> Boolean = { true },
        onPublished: () -> Unit = {},
    ): SendResult = coroutineScope {
        val failed = MutableStateFlow(false)
        // Subscribed before sending: commandFailures does not replay.
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            source.commandFailures.first { it.uniqueId == id }
            failed.value = true
        }
        try {
            val sentAt = source.states().first()[id]?.lastUpdate
            if (!claim()) return@coroutineScope SendResult.NotSent
            val sent = source.send(id, asTileWould(source.entities.value[id], command))
            if (sent is CommandResult.Rejected) {
                // Nothing went out: the reason is what tells a refused send apart from an unanswered one on the phone.
                log("widget send $id: rejected (${sent.reason})")
                return@coroutineScope SendResult.NotConfirmed
            }
            onPublished()
            // Nothing pending right after an accepted send: no prediction to confirm (a button press) or an optimistic
            // entity confirmed on the spot. The publish went out, so that is the confirmation.
            val after = source.states().first()[id]
            val entityNow = source.entities.value[id]
            if (after?.pending != true && entityNow != null) {
                return@coroutineScope SendResult.Confirmed(entityNow, after ?: EntityState(id, StateValue.Unknown), history)
            }
            val done = withTimeoutOrNull(confirmBudget) {
                combine(source.states(), failed) { states, f -> f to states[id] }.first { (f, state) -> f || state?.pending == false }
            }
            val state = done?.second
            val entity = source.entities.value[id]
            // A timeout reverts the store (pending=false) before the failure is emitted; a revert keeps lastUpdate, a confirmation moves it.
            val confirmed = done != null && !done.first && state != null && state.lastUpdate != sentAt
            if (!confirmed || entity == null) SendResult.NotConfirmed
            else SendResult.Confirmed(entity, state!!, history)
        } finally {
            watcher.cancel()
        }
    }

    /** Runs [block] with the session's source, whether history is on, and the ids the cache restored before connecting. */
    private suspend fun <T> session(
        save: Boolean,
        allowOffline: Boolean = false,
        block: suspend (MqttDiscoverySource, Boolean, Set<String>) -> T,
    ): Session<T> =
        mutex.withLock {
            withContext(context) {
                val state = profile()
                val ready = state as? ProfileState.Ready ?: return@withContext Session.Failed(Failure.NOT_CONFIGURED)
                val spec = state.toSpec(clientIdFor(installId()) + CLIENT_SUFFIX, route()) ?: return@withContext Session.Failed(Failure.NOT_CONFIGURED)
                val scope = CoroutineScope(SupervisorJob() + context)
                val transport = transports(spec, scope)
                try {
                    // Built before start(): the source subscribes to the transport's messages first (ManagedTransport contract).
                    val source = sources(transport, scope, ready.profile.prefix)
                    val key = (ready.profile as? ConnectionProfile.Direct)?.cacheKey()
                    if (key != null) source.restore(cache.load(key))
                    val cached = source.entities.value.keys
                    // Read off the phone's log: whether, and how soon, the session heard the house's state topics.
                    val opened = TimeSource.Monotonic.markNow()
                    val heard = AtomicBoolean(false)
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        source.states().first { states -> states.values.any { !it.stale && it.lastUpdate != null } }
                        heard.set(true)
                        log("widget session: first live state +${opened.ms()}ms")
                    }
                    transport.start()
                    val link = withTimeoutOrNull(connectBudget) {
                        transport.link.first { it is LinkState.Connected || (it is LinkState.Offline && it.reason in AUTH_REASONS) }
                    }
                    val failure = when (link) {
                        is LinkState.Connected -> null.also { log("widget session: connected via ${link.mode}") }
                        is LinkState.Offline -> Failure.AUTH_FAILED
                        else -> Failure.OFFLINE
                    }
                    if (failure != null && !(allowOffline && failure == Failure.OFFLINE)) return@withContext Session.Failed(failure)
                    val value = block(source, historyEnabled(ready.profile), cached)
                    if (failure == null && !heard.get()) log("widget session: no live state")
                    // Only a settled journal is complete; a partial one would shrink the house the app shows at cold start.
                    if (save && key != null && failure == null && source.hasSettled.value && !foreground()) {
                        val journal = source.journal()
                        if (journal.isNotEmpty()) cache.save(key, journal)
                    }
                    Session.Ok(value)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Session.Failed(Failure.OFFLINE)
                } finally {
                    withContext(NonCancellable) {
                        // Bounded: a close stuck on a dead network must not hold a tap's broadcast (or the next session) past its limit.
                        withTimeoutOrNull(closeBudget) {
                            try {
                                transport.close()
                            } catch (e: Exception) {
                                // close() is contractually quiet; a failure here must not hide the session's result.
                            }
                        }
                        scope.cancel()
                    }
                }
            }
        }

    private suspend fun readyProfile(): ConnectionProfile? = (profile() as? ProfileState.Ready)?.profile

    private fun historyEnabled(profile: ConnectionProfile?): Boolean = (profile as? ConnectionProfile.Direct)?.effectiveHistoryUrl() != null

    companion object {
        const val CLIENT_SUFFIX = "-widget"
        private val AUTH_REASONS = setOf(LinkState.Offline.REJECTED, LinkState.Offline.KEY_REJECTED)
    }
}
