package com.gekkotron.nidoo.source

import com.gekkotron.nidoo.climate.ClimateSink
import com.gekkotron.nidoo.climate.ClimateTopics
import com.gekkotron.nidoo.dashboards.DashboardsSink
import com.gekkotron.nidoo.flows.FLOW_LABELS_TOPIC
import com.gekkotron.nidoo.flows.FlowsSink
import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.AreasDocument
import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.CommandFailure
import com.gekkotron.nidoo.model.CommandResult
import com.gekkotron.nidoo.model.Device
import com.gekkotron.nidoo.model.Diagnostic
import com.gekkotron.nidoo.model.DiagnosticSink
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.EntityState
import com.gekkotron.nidoo.model.HubGroup
import com.gekkotron.nidoo.model.NidooJson
import com.gekkotron.nidoo.model.UiOverride
import com.gekkotron.nidoo.model.UiOverrides
import com.gekkotron.nidoo.source.discovery.DiscoveredEntity
import com.gekkotron.nidoo.source.discovery.DiscoveryResult
import com.gekkotron.nidoo.state.CommandTracker
import com.gekkotron.nidoo.state.StateStore
import com.gekkotron.nidoo.transport.LinkState
import com.gekkotron.nidoo.transport.MqttMessage
import com.gekkotron.nidoo.transport.MqttTransport
import com.gekkotron.nidoo.transport.PublishFailed
import com.gekkotron.nidoo.transport.isValidPublishTopic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Home Assistant MQTT Discovery + `nidoo/ui/…` overrides (spec §4.3). */
@OptIn(FlowPreview::class)
class MqttDiscoverySource(
    private val transport: MqttTransport,
    scope: CoroutineScope,
    private val prefix: String = DEFAULT_PREFIX,
    private val diagnostics: DiagnosticSink = DiagnosticSink.None,
    commandTimeout: Duration = 5.seconds,
    now: () -> Instant = { Clock.System.now() },
    private val flowsSink: FlowsSink? = null,
    private val dashboardsSink: DashboardsSink? = null,
    private val climateSink: ClimateSink? = null,
) : EntitySource {
    private val store = StateStore(now, diagnostics)
    private val tracker = CommandTracker(store, scope, commandTimeout)

    private val lock = SynchronizedObject()
    private val discovered = linkedMapOf<String, List<DiscoveredEntity>>() // config topic -> entities
    private val overrides = mutableMapOf<String, UiOverride>()
    private val hubGroupSpecs = mutableMapOf<String, HubGroup>() // group id -> spec
    private var areasDocument = AreasDocument()

    // What the broker is known to hold (its retained messages, or a publish it accepted). A failed write
    // rolls back to this, never to an earlier write that may itself still fail.
    private val confirmedOverrides = mutableMapOf<String, UiOverride>()
    private var confirmedAreas = AreasDocument()

    // Entity cache (spec 2026-09-25): the last payload of every handled topic, the topics received live,
    // and restored topics not yet received live (pruned when the source settles).
    private val payloads = mutableMapOf<String, String>()
    private val liveTopics = mutableSetOf<String>()
    private val restoredOnly = mutableSetOf<String>()

    /** A config, override or areas message changed what [publishEntities] builds; guarded by [lock]. */
    private var entitiesChanged = false
    private val ignoredReported = mutableSetOf<String>()
    private val _journalVersion = MutableStateFlow(0L)
    @Volatile private var settled = false
    private val _hasSettled = MutableStateFlow(false)

    /** True once the broker's replay went quiet and restored ghosts were pruned: [journal] is then complete. */
    val hasSettled: StateFlow<Boolean> = _hasSettled.asStateFlow()

    // Live messages (any), and topics received live for the first time (the broker's retained replay, not
    // steady updates): the first shows the replay started, the second when it went quiet.
    private val liveMessages = MutableStateFlow(0L)
    private val newLiveTopics = MutableStateFlow(0L)

    /** Increments whenever [journal] may have changed. */
    val journalVersion: StateFlow<Long> = _journalVersion.asStateFlow()

    private val _entities = MutableStateFlow<Map<String, Entity>>(emptyMap())
    override val entities: StateFlow<Map<String, Entity>> = _entities.asStateFlow()
    private val _devices = MutableStateFlow<Map<String, Device>>(emptyMap())
    override val devices: StateFlow<Map<String, Device>> = _devices.asStateFlow()
    private val _areas = MutableStateFlow<List<Area>>(emptyList())
    override val areas: StateFlow<List<Area>> = _areas.asStateFlow()
    override val commandFailures: SharedFlow<CommandFailure> = tracker.failures
    override val link: StateFlow<LinkState> = transport.link
    private val _hubGroups = MutableStateFlow<Map<String, HubGroup>>(emptyMap())
    override val hubGroups: StateFlow<Map<String, HubGroup>> = _hubGroups.asStateFlow()

    // The hub publishes HA-discovery under its own `nidoo/` prefix (alarm panel, groups, virtual
    // entities, …), beside whatever prefix a legacy controller like Jeedom publishes under; the app
    // reads both. `nidoo/#` subsumes `nidoo/ui/#` so it drops out.
    private val prefixes: Set<String> = linkedSetOf(prefix, HUB_PREFIX)
    private val baseFilters = prefixes.map { "$it/#" }.toSet()
    private val stateTopics = MutableStateFlow<Set<String>>(emptySet())
    private val subscriptionMutex = Mutex()
    private var appliedStateTopics = emptySet<String>() // guarded by subscriptionMutex

    init {
        if (climateSink != null) {
            climateSink.clear()
            scope.onEachLinkUp(link) { climateSink.markLinkUp() }
        }
        if (dashboardsSink != null) {
            dashboardsSink.clear()
            scope.onEachLinkUp(link) { dashboardsSink.markLinkUp() }
        }
        if (flowsSink != null) {
            flowsSink.clear()
            scope.onEachLinkUp(link) { flowsSink.markLinkUp() }
        }
        // Undispatched so the collector is subscribed before any subscription can replay retained messages. What is
        // waiting is read as one batch, the house rebuilt once at its end: rebuilt per config, a few hundred configs
        // took a phone seconds, longer than a widget session lasts.
        val inbox = Channel<MqttMessage>(Channel.UNLIMITED)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { transport.messages().collect { inbox.send(it) } }
        scope.launch {
            for (first in inbox) {
                handle(first)
                while (true) handle(inbox.tryReceive().getOrNull() ?: break)
                publishEntitiesIfChanged()
            }
        }
        scope.launch {
            // Through the same lock as [subscribeStatesNow], so this first pass can never drop topics it already applied.
            subscriptionMutex.withLock { transport.setSubscriptions(baseFilters + appliedStateTopics) }
            stateTopics.debounce(SUBSCRIPTION_DEBOUNCE).collect { applyStateTopics(it) }
        }
        scope.launch {
            awaitReplayed(link, liveMessages, newLiveTopics)
            settle()
        }
    }

    override fun states(): Flow<Map<String, EntityState>> = store.states

    /**
     * Subscribes to the current state topics now rather than after [SUBSCRIPTION_DEBOUNCE]. A short widget session calls
     * it before sending, so the device's answer cannot arrive before we listen for it.
     */
    suspend fun subscribeStatesNow() = applyStateTopics(stateTopics.value)

    private suspend fun applyStateTopics(topics: Set<String>) = subscriptionMutex.withLock {
        if (topics == appliedStateTopics) return@withLock
        appliedStateTopics = topics
        transport.setSubscriptions(baseFilters + topics)
        store.retainPayloads(topics)
    }

    override suspend fun send(uniqueId: String, command: Command): CommandResult =
        publishCommand(_entities.value[uniqueId], uniqueId, command, store, tracker, transport)

    /**
     * Applies locally, then publishes retained. A default override removes the retained message (an
     * empty payload) instead of leaving `{}` behind. If the broker does not take it, the local change is
     * rolled back, unless something newer replaced it meanwhile, and [PublishFailed] is rethrown:
     * otherwise the phone would show an edit that the retained value undoes at the next reconnect.
     *
     * A timed-out publish can still land later (see [com.gekkotron.nidoo.transport.DirectMqttTransport.publish]):
     * the rollback above may end up undone once the broker actually applies it.
     */
    override suspend fun setOverride(uniqueId: String, override: UiOverride) {
        require(uniqueId.isNotEmpty() && uniqueId != AREAS_ID && isValidPublishTopic(UI_PREFIX + uniqueId)) {
            "unique_id '$uniqueId' cannot be used in an override topic"
        }
        val cleared = override == UiOverride()
        synchronized(lock) { overrides.putOrRemove(uniqueId, override.takeUnless { cleared }) }
        publishEntities()
        val payload = if (cleared) ByteArray(0) else UiOverrides.encode(override).encodeToByteArray()
        try {
            transport.publish(UI_PREFIX + uniqueId, payload, qos = 1, retain = true)
        } catch (e: PublishFailed) {
            synchronized(lock) {
                if (overrides[uniqueId] == override.takeUnless { cleared }) overrides.putOrRemove(uniqueId, confirmedOverrides[uniqueId])
            }
            publishEntities()
            throw e
        }
        synchronized(lock) { confirmedOverrides.putOrRemove(uniqueId, override.takeUnless { cleared }) }
    }

    override suspend fun setAreas(areas: List<Area>) {
        val document = AreasDocument(areas)
        synchronized(lock) { areasDocument = document }
        publishEntities()
        val json = NidooJson.encodeToString(AreasDocument.serializer(), document)
        try {
            transport.publish(AREAS_TOPIC, json.encodeToByteArray(), qos = 1, retain = true)
        } catch (e: PublishFailed) {
            synchronized(lock) { if (areasDocument == document) areasDocument = confirmedAreas }
            publishEntities()
            throw e
        }
        synchronized(lock) { confirmedAreas = document }
    }

    override suspend fun restore(messages: Map<String, String>) {
        if (settled) return // the broker already replayed everything; a late cache would only add ghosts
        val ordered = messages.entries.sortedBy { (topic, _) -> restoreRank(topic, prefixes) }
        for ((topic, payload) in ordered) handle(MqttMessage(topic, payload.encodeToByteArray(), retained = true), restored = true)
        publishEntitiesIfChanged()
    }

    /** What the cache should hold now: the topics that currently build [entities], [areas] and [states]. */
    fun journal(): Map<String, String> = synchronized(lock) {
        val keep = buildSet {
            addAll(discovered.keys)
            overrides.keys.forEach { add(UI_PREFIX + it) }
            hubGroupSpecs.keys.forEach { add(HUB_GROUP_PREFIX + it + HUB_GROUP_DEFINITION_SUFFIX) }
            if (areasDocument.areas.isNotEmpty()) add(AREAS_TOPIC)
            addAll(store.subscriptionTopics())
        }
        payloads.filterKeys { it in keep }.mapNotNull { (topic, payload) -> redact(topic, payload, prefixes)?.let { topic to it } }.toMap()
    }

    /** The broker has replayed what it holds: restored configs and overrides it did not re-send are gone. */
    private fun settle() {
        synchronized(lock) {
            settled = true
            for (topic in restoredOnly) {
                payloads.remove(topic)
                when {
                    topic == AREAS_TOPIC -> {
                        areasDocument = AreasDocument()
                        confirmedAreas = areasDocument
                    }
                    topic.startsWith(UI_PREFIX) -> topic.removePrefix(UI_PREFIX).let {
                        overrides.remove(it)
                        confirmedOverrides.remove(it)
                    }
                    topic.startsWith(HUB_GROUP_PREFIX) && topic.endsWith(HUB_GROUP_DEFINITION_SUFFIX) ->
                        hubGroupSpecs.remove(hubGroupIdOf(topic))
                    else -> discovered.remove(topic)
                }
            }
            _hubGroups.value = hubGroupSpecs.toMap()
            restoredOnly.clear()
        }
        publishEntities()
        store.settle()
        _journalVersion.value++
        _hasSettled.value = true
        dashboardsSink?.markReplayed()
    }

    /**
     * The whole message is applied under [lock], so a restored message can never interleave with a live one
     * (or with [settle]) between its check and its effect. [publishEntities] and the store re-enter or nest
     * inside it in the usual source -> store order.
     */
    private fun handle(message: MqttMessage, restored: Boolean = false): Unit = synchronized(lock) {
        val topic = message.topic
        try {
            val payload = message.payloadString()
            val flowId = flowIdOf(topic)
            val dashboardId = dashboardIdOf(topic)
            val climateDocument = isClimateDocument(topic)
            val labelCatalog = topic == FLOW_LABELS_TOPIC
            val ignoredDocument = flowId == null && dashboardId == null && isIgnoredUiDocument(topic)
            // The phone no longer owns voice shortcuts; retained ones still match `nidoo/#` and are dropped untouched.
            if (topic.startsWith(RETIRED_VOICE_SHORTCUT_PREFIX)) return
            // flows, their label catalog and dashboards are never cached; the broker's retained replay is the truth
            if ((flowId != null || dashboardId != null || climateDocument || labelCatalog) && restored) return
            if (ignoredDocument) {
                if (!restored && ignoredReported.add(topic)) report("$topic: not an override, ignored")
                return
            }
            if (restored) {
                if (settled || topic in liveTopics) return
                restoredOnly += topic
            } else {
                liveMessages.value++
                if (liveTopics.add(topic)) newLiveTopics.value++
                restoredOnly -= topic
            }
            if (payload.isEmpty()) payloads.remove(topic) else payloads[topic] = payload
            when {
                flowId != null -> flowsSink?.onRetained(flowId, payload.ifEmpty { null })
                labelCatalog -> flowsSink?.onLabels(payload.ifEmpty { null })
                topic == AREAS_TOPIC -> onAreas(payload)
                dashboardId != null -> dashboardsSink?.onRetained(dashboardId, payload.ifEmpty { null })
                climateDocument -> ClimateTopics.parse(topic)?.let { (zone, doc) ->
                    climateSink?.onRetained(zone, doc, payload.ifEmpty { null })
                }
                topic.startsWith(UI_PREFIX) -> onOverride(topic.removePrefix(UI_PREFIX), payload)
                topic.startsWith(HUB_GROUP_PREFIX) && topic.endsWith(HUB_GROUP_DEFINITION_SUFFIX) ->
                    onHubGroupDefinition(hubGroupIdOf(topic), payload)
                else -> when (val r = parseDiscovery(topic, payload, prefixes)) {
                    DiscoveryResult.NotDiscovery -> {
                        // A state or availability message must find the entities of the configs read before it.
                        publishEntitiesIfChanged()
                        store.onMessage(topic, payload, restored, retained = message.retained)
                    }
                    DiscoveryResult.Removed -> replaceDiscovered(topic, null)
                    // Like HA: an invalid update is logged and the previously discovered entities are kept.
                    is DiscoveryResult.Skipped -> report("$topic: ${r.reason}")
                    is DiscoveryResult.Entities -> {
                        r.skipped.forEach { report("$topic: $it") }
                        replaceDiscovered(topic, r.items)
                    }
                }
            }
            _journalVersion.value++
        } catch (e: Exception) {
            report("unexpected error handling $topic: $e")
        }
    }

    private fun onAreas(payload: String) {
        val document = if (payload.isEmpty()) {
            AreasDocument()
        } else {
            runCatching { NidooJson.decodeFromString(AreasDocument.serializer(), payload) }.getOrNull()
                ?: return report("$AREAS_TOPIC: invalid areas document")
        }
        synchronized(lock) {
            areasDocument = document
            confirmedAreas = document
            entitiesChanged = true
        }
    }

    private fun onHubGroupDefinition(id: String, payload: String) {
        synchronized(lock) {
            if (payload.isBlank()) {
                hubGroupSpecs.remove(id)
            } else {
                val spec = HubGroup.parse(id, payload)
                if (spec != null) hubGroupSpecs[id] = spec else {
                    hubGroupSpecs.remove(id)
                    report("$HUB_GROUP_PREFIX$id$HUB_GROUP_DEFINITION_SUFFIX: invalid group spec")
                }
            }
            _hubGroups.value = hubGroupSpecs.toMap()
        }
    }

    private fun onOverride(uniqueId: String, payload: String) {
        val override = if (payload.isEmpty()) null else UiOverrides.decode(payload) ?: return report("$UI_PREFIX$uniqueId: invalid override")
        synchronized(lock) {
            overrides.putOrRemove(uniqueId, override)
            confirmedOverrides.putOrRemove(uniqueId, override)
            entitiesChanged = true
        }
    }

    private fun replaceDiscovered(topic: String, items: List<DiscoveredEntity>?) {
        synchronized(lock) {
            if (items == null) discovered.remove(topic) else discovered[topic] = items
            entitiesChanged = true
        }
    }

    /** Rebuilds once for every message read since the last rebuild; the callers of [handle] end with it. */
    private fun publishEntitiesIfChanged(): Unit = synchronized(lock) {
        if (entitiesChanged) publishEntities()
    }

    /** Rebuilds and publishes everything under [lock], so a stale snapshot can never be written last. */
    private fun publishEntities(): Unit = synchronized(lock) {
        entitiesChanged = false
        val snapshot = assembleSnapshot(discovered.values.flatten(), overrides, areasDocument.areas)
        // Lock order is always source -> store; the store never calls back into the source.
        store.setEntities(snapshot.entities.values)
        // Devices before the entities that point at them: whoever combines the two never sees an entity whose device
        // is not published yet (it would be listed under its own name, a whole batch at once).
        _devices.value = snapshot.devices
        _entities.value = snapshot.entities
        _areas.value = snapshot.areas
        stateTopics.value = store.subscriptionTopics()
    }

    private fun <V : Any> MutableMap<String, V>.putOrRemove(key: String, value: V?) {
        if (value == null) remove(key) else this[key] = value
    }

    private fun report(message: String) = diagnostics.report(Diagnostic("discovery", message))

    companion object {
        const val DEFAULT_PREFIX = "homeassistant"
        const val HUB_PREFIX = "nidoo"
        const val UI_PREFIX = "nidoo/ui/"
        const val RETIRED_VOICE_SHORTCUT_PREFIX = "nidoo/voice/shortcut/"
        const val FLOW_PREFIX = "$HUB_PREFIX/automation/"
        const val HUB_GROUP_PREFIX = "nidoo/group/"
        const val HUB_GROUP_DEFINITION_SUFFIX = "/definition"
        const val DASHBOARD_PREFIX = UI_PREFIX + "dashboards/"
        const val AREAS_ID = "_areas"
        const val AREAS_TOPIC = UI_PREFIX + AREAS_ID
        val SUBSCRIPTION_DEBOUNCE: Duration = 500.milliseconds
        val SETTLE_QUIET: Duration = 2.seconds
        val SETTLE_MAX: Duration = 10.seconds
    }
}
