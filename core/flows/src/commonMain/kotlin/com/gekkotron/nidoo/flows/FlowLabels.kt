package com.gekkotron.nidoo.flows

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/** The retained topic of the hub's flow label catalog (`[topics] flow_labels`, default `nidoo/flow_labels`). */
const val FLOW_LABELS_TOPIC = "nidoo/flow_labels"

/**
 * A label of the hub's catalog: a name and a colour given to a group of flows. [color] is one of `blue`, `amber`,
 * `green`, `red`, `purple`, `teal`, `pink` or `slate`; [choice] is the id of the choice it belongs to, if any.
 */
@Serializable
data class FlowLabel(
    val id: String,
    val name: String,
    val color: String = DEFAULT_LABEL_COLOR,
    val choice: String? = null,
)

/** A set of labels of which one is [current] (the label picked last, null until the first pick). */
@Serializable
data class FlowChoice(val id: String, val name: String, val current: String? = null)

/** The hub's label catalog (`nidoo/flow_labels`). A hub without labels publishes none: the catalog is then empty. */
@Serializable
data class FlowLabelCatalog(
    val labels: List<FlowLabel> = emptyList(),
    val choices: List<FlowChoice> = emptyList(),
) {
    val isEmpty: Boolean get() = labels.isEmpty()

    fun label(id: String): FlowLabel? = labels.firstOrNull { it.id == id }

    /** The choice [labelId] belongs to; null for a standalone label, an unknown label, or a choice the catalog lacks. */
    fun choiceOf(labelId: String): FlowChoice? =
        label(labelId)?.choice?.let { c -> choices.firstOrNull { it.id == c } }

    /** [choiceId]'s labels, in catalog order. */
    fun labelsOf(choiceId: String): List<FlowLabel> = labels.filter { it.choice == choiceId }

    /** The labels in no (known) choice. */
    val standalone: List<FlowLabel> get() = labels.filter { choiceOf(it.id) == null }

    /** Each choice's labels, choice by choice, then the standalone labels: the order the web UI lists them in. */
    val ordered: List<FlowLabel> get() = choices.flatMap { labelsOf(it.id) } + standalone

    /** True when [labelId] can be picked: it is in a choice of at least two labels. */
    fun canPick(labelId: String): Boolean = choiceOf(labelId)?.let { labelsOf(it.id).size >= 2 } ?: false

    fun encode(): String = flowsJson.encodeToString(this)
}

const val DEFAULT_LABEL_COLOR = "slate"

/**
 * Reads the retained catalog: null or empty means no catalog (an empty one); a document that is not a catalog is
 * null, so the caller keeps what it had. Labels without an id or a name are dropped.
 */
fun parseFlowLabelCatalog(payload: String?): FlowLabelCatalog? {
    if (payload.isNullOrBlank()) return FlowLabelCatalog()
    return try {
        val root = flowsJson.parseToJsonElement(payload) as? JsonObject ?: return null
        val catalog = flowsJson.decodeFromJsonElement<FlowLabelCatalog>(root)
        catalog.copy(
            labels = catalog.labels.filter { it.id.isNotBlank() && it.name.isNotBlank() },
            choices = catalog.choices.filter { it.id.isNotBlank() },
        )
    } catch (e: Exception) {
        null
    }
}

/** What a label switch does: `pick` a label of a choice, or turn every flow carrying a label `on` or `off`. */
enum class LabelAction(val wire: String) { Pick("pick"), On("on"), Off("off") }

/** A flow a switch could not change, and why (`invalid`, or the hub's write error). */
@Serializable
data class SkippedFlow(val id: String, val name: String = id, val reason: String = "")

/** The hub's answer to a label switch: only the flows it changed, and the ones it could not. */
@Serializable
data class LabelSwitchResult(
    val label: String,
    val action: String,
    val enabled: List<String> = emptyList(),
    val disabled: List<String> = emptyList(),
    val skipped: List<SkippedFlow> = emptyList(),
)

/** What a switch would change, the way the hub decides it; [catalog] carries the new current label after a pick. */
data class LabelSwitchPlan(val enabled: List<String>, val disabled: List<String>, val catalog: FlowLabelCatalog)

/**
 * The hub's switch rules (docs/users/flows.md, "Labels and choices"): a pick turns on every flow carrying the label
 * and off every flow carrying another label of its choice (a flow carrying both is turned on), then makes it the
 * current label; on / off switch every flow carrying the label. Only flows not already in the right state change.
 * Null for an unknown label or a pick the label does not allow.
 */
fun planLabelSwitch(flows: List<FlowDto>, catalog: FlowLabelCatalog, labelId: String, action: LabelAction): LabelSwitchPlan? {
    catalog.label(labelId) ?: return null
    val wanted: Map<String, Boolean> = when (action) {
        LabelAction.On, LabelAction.Off -> flows.filter { labelId in it.labels }.associate { it.id to (action == LabelAction.On) }
        LabelAction.Pick -> {
            if (!catalog.canPick(labelId)) return null
            val choice = catalog.choiceOf(labelId)!!
            val others = catalog.labelsOf(choice.id).map { it.id }.toSet() - labelId
            flows.mapNotNull { f ->
                when {
                    labelId in f.labels -> f.id to true
                    f.labels.any { it in others } -> f.id to false
                    else -> null
                }
            }.toMap()
        }
    }
    val changed = flows.filter { f -> wanted[f.id]?.let { it != f.enabled } ?: false }
    val newCatalog = if (action == LabelAction.Pick) {
        val choiceId = catalog.choiceOf(labelId)!!.id
        catalog.copy(choices = catalog.choices.map { if (it.id == choiceId) it.copy(current = labelId) else it })
    } else {
        catalog
    }
    return LabelSwitchPlan(
        enabled = changed.filter { wanted.getValue(it.id) }.map { it.id },
        disabled = changed.filterNot { wanted.getValue(it.id) }.map { it.id },
        catalog = newCatalog,
    )
}
