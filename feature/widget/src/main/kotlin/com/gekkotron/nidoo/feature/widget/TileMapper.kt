package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.feature.widget.model.TileIcon
import com.gekkotron.nidoo.feature.widget.model.TileSnapshot
import com.gekkotron.nidoo.feature.widget.model.TileStatus
import com.gekkotron.nidoo.feature.widget.model.TileValue
import com.gekkotron.nidoo.history.HistoryRefs
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.EntityState
import com.gekkotron.nidoo.model.Kind
import com.gekkotron.nidoo.model.StateValue
import kotlin.math.roundToInt

/** Entity + state → what the widget stores (widgets spec §3.2). Pure. */
object TileMapper {
    /**
     * [previous] carries memory across refreshes (last climate mode, last live time). [complete] = discovery settled, so a
     * missing entity may be gone: the cached tile is kept until it has been missing from [TileSnapshot.REMOVED_AFTER_MISSES]
     * settled refreshes in a row, then shown as removed. Returns null for an id never seen at all. A missing or unknown
     * [state] keeps the previous value. A tile left pending or failed by a tap comes out failed until a live state is heard.
     */
    fun map(entity: Entity?, state: EntityState?, previous: TileSnapshot?, historyEnabled: Boolean, complete: Boolean): TileSnapshot? {
        if (entity == null) {
            if (previous == null) return null
            if (!complete || previous.status == TileStatus.REMOVED) return previous
            val misses = previous.missingCount + 1
            return if (misses >= TileSnapshot.REMOVED_AFTER_MISSES) {
                previous.copy(status = TileStatus.REMOVED, pendingSince = null, missingCount = misses)
            } else {
                previous.copy(missingCount = misses)
            }
        }
        val liveAt = state?.lastUpdate?.takeIf { !state.stale }
        val caps = entity.capabilities
        // Before discovery settles the config may come from the cache, where the alarm code is redacted (so "no code"):
        // never drop a code requirement seen earlier until the live config has replayed.
        val keep = if (complete) null else previous
        val codeArm = caps.codeArmRequired || keep?.codeArmRequired == true
        val codeDisarm = caps.codeDisarmRequired || keep?.codeDisarmRequired == true
        val codeFormat = if (!caps.codeArmRequired && !caps.codeDisarmRequired && keep != null && (codeArm || codeDisarm)) keep.codeFormat else caps.codeFormat
        val climateMode = (state?.value as? StateValue.Climate)?.mode
        // A short session that settles without hearing a non-retained state resets it to Unknown: that is "nothing
        // heard", not "no value", so the tile keeps what it showed. updatedAt stays put, which is what labels it as old.
        val unheard = state == null || state.value == StateValue.Unknown
        // A tap whose answer was never seen (still pending, or already marked failed) is only settled by hearing the
        // house live. Until then it keeps "!": a kept or cached value must not pass for the confirmed result of the tap.
        val tapUnanswered = previous?.status == TileStatus.PENDING || previous?.status == TileStatus.FAILED
        return TileSnapshot(
            uniqueId = entity.uniqueId,
            // The source has already folded the override name into Entity.name.
            name = entity.name,
            kind = entity.kind,
            icon = iconOf(entity),
            value = if (unheard) previous?.value ?: TileValue.None else valueOf(entity, state!!.value),
            available = state?.available ?: true,
            alarmModes = entity.capabilities.alarmModes,
            codeArmRequired = codeArm,
            codeDisarmRequired = codeDisarm,
            codeFormat = codeFormat,
            hvacModes = entity.capabilities.hvacModes,
            lastOnMode = climateMode?.takeIf { it != "off" } ?: previous?.lastOnMode,
            historyAvailable = historyEnabled && HistoryRefs.of(entity) != null,
            status = if (tapUnanswered && liveAt == null) TileStatus.FAILED else TileStatus.OK,
            pendingSince = null,
            updatedAt = liveAt?.toEpochMilliseconds() ?: previous?.updatedAt,
        )
    }

    private fun valueOf(entity: Entity, value: StateValue): TileValue = when (value) {
        StateValue.Unknown, StateValue.Unsupported -> TileValue.None
        is StateValue.OnOff -> if (entity.kind == Kind.BINARY_SENSOR) TileValue.Contact(entity.deviceClass, value.on) else TileValue.OnOff(value.on)
        is StateValue.Light -> TileValue.Light(value.on, value.brightness?.let { (it * 100 / 255.0).roundToInt() })
        is StateValue.Numeric -> TileValue.Measure(value.value, entity.unit)
        is StateValue.Text -> TileValue.Text(value.value)
        is StateValue.Cover -> TileValue.Cover(value.state, value.position)
        is StateValue.Climate -> TileValue.Climate(value.mode, value.current, value.target)
        is StateValue.Alarm -> TileValue.Alarm(value.state)
        is StateValue.Vacuum -> value.state?.let { TileValue.Text(it) } ?: TileValue.None
        is StateValue.MediaPlayer ->
            if (value.state == "idle") TileValue.None else TileValue.Media(value.title, playing = value.state == "playing")
    }

    private fun iconOf(entity: Entity): TileIcon = when (entity.kind) {
        Kind.LIGHT -> TileIcon.LIGHT
        Kind.SWITCH -> TileIcon.SWITCH
        Kind.COVER -> TileIcon.COVER
        Kind.CLIMATE -> TileIcon.CLIMATE
        Kind.ALARM_PANEL -> TileIcon.ALARM
        Kind.BUTTON -> TileIcon.BUTTON
        Kind.SENSOR -> if (entity.deviceClass == "temperature") TileIcon.TEMPERATURE else TileIcon.SENSOR
        Kind.MEDIA_PLAYER -> TileIcon.MEDIA
        Kind.BINARY_SENSOR, Kind.NUMBER, Kind.SELECT, Kind.VACUUM, Kind.WATER_HEATER -> TileIcon.SENSOR
    }
}
