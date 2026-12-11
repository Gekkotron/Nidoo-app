package com.gekkotron.nidoo.source

import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.Device
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.UNASSIGNED_AREA
import com.gekkotron.nidoo.model.UiOverride
import com.gekkotron.nidoo.model.effectiveKind
import com.gekkotron.nidoo.source.discovery.DiscoveredEntity
import com.gekkotron.nidoo.source.discovery.LightAttachment
import com.gekkotron.nidoo.source.discovery.SensorAttachment

/** What [MqttDiscoverySource] publishes, built in one go so the three flows always agree. */
internal class DiscoverySnapshot(val entities: Map<String, Entity>, val devices: Map<String, Device>, val areas: List<Area>)

/** Builds the published entities, devices and rooms from every discovered entity, its UI override and the declared rooms. */
internal fun assembleSnapshot(all: List<DiscoveredEntity>, overrides: Map<String, UiOverride>, declared: List<Area>): DiscoverySnapshot {
    val raws = all.map { d ->
        val ui = overrides[d.entity.uniqueId] ?: UiOverride()
        Triple(d, ui, resolveArea(ui.area ?: d.device?.suggestedArea ?: d.device?.pathArea ?: UNASSIGNED_AREA, declared))
    }
    // Undeclared rooms that differ only in case ("salon" from a path, "Salon" from suggested_area)
    // are one room, under the first spelling in sort order.
    val declaredIds = declared.mapTo(mutableSetOf()) { it.id }
    val canonical = raws.map { it.third }.filter { it !in declaredIds && it != UNASSIGNED_AREA }
        .groupBy { it.lowercase() }.mapValues { (_, spellings) -> spellings.min() }
    val entities = raws.associate { (d, ui, raw) ->
        val area = canonical[raw.lowercase()]?.takeIf { raw !in declaredIds } ?: raw
        val named = d.entity.copy(name = ui.name ?: d.entity.name, area = area, ui = ui)
        d.entity.uniqueId to named.copy(kind = effectiveKind(d.entity.protocolKind, ui))
    }
    // Recomputed from scratch every time, so it stays correct regardless of the order the cover
    // and its "Moving" sensor arrive in, and clears when either is removed.
    // SensorAttachment wins a conflict: it is applied last.
    val partOf = LightAttachment.compute(entities.values) + SensorAttachment.compute(entities.values)
    val attached = entities.mapValues { (id, e) -> partOf[id]?.let { e.copy(partOf = it) } ?: e }
    return DiscoverySnapshot(attached, all.mapNotNull { it.device }.associateBy { it.id }, computeAreas(declared, attached.values))
}

private fun resolveArea(raw: String, declared: List<Area>): String =
    declared.firstOrNull { it.id == raw || it.name.equals(raw, ignoreCase = true) }?.id ?: raw

/** "julien" → "Julien", "salle_de_bain" → "Salle de bain"; the id stays raw. */
private fun implicitName(raw: String): String =
    raw.replace('_', ' ').replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

private fun computeAreas(declared: List<Area>, entities: Collection<Entity>): List<Area> {
    val used = entities.mapTo(mutableSetOf()) { it.area }
    val declaredIds = declared.mapTo(mutableSetOf()) { it.id }
    val ordered = declared.sortedWith(compareBy<Area>({ it.order ?: Int.MAX_VALUE }, { it.name }))
    val implicit = (used - declaredIds - UNASSIGNED_AREA).sorted().map { Area(it, implicitName(it)) }
    val unassigned = if (UNASSIGNED_AREA in used && UNASSIGNED_AREA !in declaredIds) listOf(Area(UNASSIGNED_AREA, UNASSIGNED_AREA)) else emptyList()
    return ordered + implicit + unassigned
}
