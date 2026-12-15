package com.gekkotron.nidoo.flows

/**
 * The writes the app makes to the hub's flows: flip one on or off, run one, re-time a wake-up alarm, rename one, file one
 * under a room, set the labels a flow carries, or switch a label.
 */
interface FlowsClient {
    suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit>

    /** Asks the hub to run flow [id] now (`202` on success, `422` when disabled, invalid or busy). */
    suspend fun run(id: String): Result<Unit> = Result.failure(UnsupportedOperationException("run"))

    /** Re-times wake-up alarm [id] on the hub. [days] is 0 = Sunday .. 6 = Saturday. */
    suspend fun setWakeUp(id: String, hour: Int, minute: Int, days: List<Int>): Result<Unit> =
        Result.failure(UnsupportedOperationException("setWakeUp"))

    /** Renames flow [id] to [name] (`422` for a blank or overlong name, `404` from a hub older than renaming). */
    suspend fun rename(id: String, name: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("rename"))

    /** Files flow [id] under room [area] (an area id), or under none with null (`404` from a hub older than rooms). */
    suspend fun setArea(id: String, area: String?): Result<Unit> =
        Result.failure(UnsupportedOperationException("setArea"))

    /** Sets the label ids flow [id] carries (`404` from a hub older than labels). */
    suspend fun setLabels(id: String, labels: List<String>): Result<Unit> =
        Result.failure(UnsupportedOperationException("setLabels"))

    /** Switches label [label]: picks it in its choice, or turns every flow carrying it on or off. */
    suspend fun switchLabel(label: String, action: LabelAction): Result<LabelSwitchResult> =
        Result.failure(UnsupportedOperationException("switchLabel"))
}

/**
 * The longest flow name the hub takes, in characters (code points) after the trim; a longer one is a `422`. It is the
 * hub's cap on ambiance names, so both kinds of name read the same.
 */
const val FLOW_NAME_MAX_LENGTH = 60

/** Whether [name], trimmed, is longer than [FLOW_NAME_MAX_LENGTH] characters; a surrogate pair is one character. */
fun isFlowNameTooLong(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed.length - trimmed.count { it.isLowSurrogate() } > FLOW_NAME_MAX_LENGTH
}

/** Sends every call to the client [pick] returns at that moment (the demo's or the hub's). */
class RoutingFlowsClient(private val pick: suspend () -> FlowsClient) : FlowsClient {
    override suspend fun setEnabled(id: String, enabled: Boolean) = pick().setEnabled(id, enabled)
    override suspend fun run(id: String) = pick().run(id)
    override suspend fun setWakeUp(id: String, hour: Int, minute: Int, days: List<Int>) = pick().setWakeUp(id, hour, minute, days)
    override suspend fun rename(id: String, name: String) = pick().rename(id, name)
    override suspend fun setArea(id: String, area: String?) = pick().setArea(id, area)
    override suspend fun setLabels(id: String, labels: List<String>) = pick().setLabels(id, labels)
    override suspend fun switchLabel(label: String, action: LabelAction) = pick().switchLabel(label, action)
}
