package com.gekkotron.nidoo.source

import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.CommandResult
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.StateValue
import com.gekkotron.nidoo.state.CommandTracker
import com.gekkotron.nidoo.state.StateStore
import com.gekkotron.nidoo.state.kinds.Encoded
import com.gekkotron.nidoo.state.kinds.KindMappers
import com.gekkotron.nidoo.state.mqtt.MqttBindings
import com.gekkotron.nidoo.transport.MqttTransport
import com.gekkotron.nidoo.transport.PublishFailed

/**
 * Encodes [command] for [entity] and publishes it. The prediction is tracked until a feedback topic confirms
 * it, or confirmed at once when the entity has none (optimistic).
 */
internal suspend fun publishCommand(
    entity: Entity?,
    uniqueId: String,
    command: Command,
    store: StateStore,
    tracker: CommandTracker,
    transport: MqttTransport,
): CommandResult {
    entity ?: return CommandResult.Rejected("unknown entity $uniqueId")
    val bindings = entity.bindings as? MqttBindings ?: return CommandResult.Rejected("not an MQTT entity")
    val state = store.states.value[uniqueId]
    if (state != null && !state.available) return CommandResult.Rejected("unavailable")
    val mapper = KindMappers.forEntity(entity)
    val previous = state?.value ?: StateValue.Unknown
    val publish = when (val encoded = mapper.encode(bindings, command, previous)) {
        is Encoded.NotSupported -> return CommandResult.Rejected(encoded.reason)
        is Encoded.Publish -> encoded
    }
    val confirmBy = if (bindings.bool("optimistic", false)) emptySet() else mapper.feedbackTopics(bindings, command)
    val hasFeedback = confirmBy.isNotEmpty()
    val predicted = mapper.predict(command, previous)
    tracker.track(uniqueId, command, predicted, hasFeedback, confirmBy)
    try {
        for (m in publish.messages) transport.publish(m.topic, m.payload.encodeToByteArray(), m.qos, m.retain)
    } catch (e: PublishFailed) {
        tracker.abort(uniqueId)
        return CommandResult.Rejected(e.message ?: "publish failed")
    } catch (e: Throwable) {
        // Cancelled mid-publish (the caller left) or an unexpected error: without this, an entity with no
        // feedback (no timeout armed) would show its prediction as pending until its next state message.
        tracker.abort(uniqueId)
        throw e
    }
    if (!hasFeedback) store.confirmPending(uniqueId, predicted?.let { mapper.settle(command, it) })
    return CommandResult.Accepted
}
