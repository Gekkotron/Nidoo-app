package com.gekkotron.nidoo.flows

import com.gekkotron.nidoo.transport.LinkState
import com.gekkotron.nidoo.transport.MqttTransport
import com.gekkotron.nidoo.transport.PublishFailed
import com.gekkotron.nidoo.transport.TransportMode
import kotlinx.serialization.encodeToString

/** The retained topic prefix of the hub's flows (`nidoo/automation/<id>`). */
const val FLOW_TOPIC_PREFIX = "nidoo/automation/"

/**
 * Flow writes for the demo house, which has no hub to call: each write is applied the way the hub would, then
 * published as the new retained flow (and catalog) documents to the demo broker through [publishRetained]. The
 * changes come back through the source like the hub's own publishes. [snapshot] is what the app shows now.
 */
class DemoFlowsClient(
    private val snapshot: () -> FlowsSnapshot,
    private val publishRetained: suspend (topic: String, payload: String) -> Unit,
) : FlowsClient {
    /**
     * Publishes retained to [transport], and only while it is linked to the demo broker: the hub alone writes these
     * topics on a real broker, so a write racing a switch to a real house fails instead.
     */
    constructor(snapshot: () -> FlowsSnapshot, transport: MqttTransport) : this(
        snapshot,
        { topic, payload ->
            if (transport.link.value != LinkState.Connected(TransportMode.DEMO)) throw PublishFailed("not the demo house")
            transport.publish(topic, payload.encodeToByteArray(), qos = 1, retain = true)
        },
    )

    override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = runCatching {
        publish(flow(id).copy(enabled = enabled))
    }

    /** Like the hub: the name is trimmed, and a blank or overlong one is refused. */
    override suspend fun rename(id: String, name: String): Result<Unit> = runCatching {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || isFlowNameTooLong(trimmed)) throw FlowsHttpError(422)
        publish(flow(id).copy(name = trimmed))
    }

    /** The demo house has no area list to check against, so any room id (or none) is taken as is. */
    override suspend fun setArea(id: String, area: String?): Result<Unit> = runCatching {
        publish(flow(id).copy(area = area))
    }

    /** Like the hub: sorted and de-duplicated; a label the catalog lacks is refused unless the flow already carries it. */
    override suspend fun setLabels(id: String, labels: List<String>): Result<Unit> = runCatching {
        val flow = flow(id)
        val catalog = snapshot().catalog
        if (labels.any { catalog.label(it) == null && it !in flow.labels }) throw FlowsHttpError(422)
        publish(flow.copy(labels = labels.distinct().sorted()))
    }

    override suspend fun switchLabel(label: String, action: LabelAction): Result<LabelSwitchResult> = runCatching {
        val snap = snapshot()
        val plan = planLabelSwitch(snap.flows, snap.catalog, label, action) ?: throw FlowsHttpError(422)
        val byId = snap.flows.associateBy { it.id }
        plan.enabled.forEach { publish(byId.getValue(it).copy(enabled = true)) }
        plan.disabled.forEach { publish(byId.getValue(it).copy(enabled = false)) }
        if (plan.catalog != snap.catalog) publishRetained(FLOW_LABELS_TOPIC, plan.catalog.encode())
        LabelSwitchResult(label, action.wire, plan.enabled, plan.disabled)
    }

    private fun flow(id: String): FlowDto = snapshot().flows.firstOrNull { it.id == id } ?: throw FlowsHttpError(404)

    private suspend fun publish(flow: FlowDto) = publishRetained(FLOW_TOPIC_PREFIX + flow.id, flowsJson.encodeToString(flow))
}
