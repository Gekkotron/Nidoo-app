package com.gekkotron.nidoo.feature.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gekkotron.nidoo.history.HistoryClient
import com.gekkotron.nidoo.history.trend24h
import com.gekkotron.nidoo.history.HistoryTrend
import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.UNASSIGNED_AREA
import com.gekkotron.nidoo.model.UiOverride
import com.gekkotron.nidoo.source.EntitySource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import com.gekkotron.nidoo.format.systemLocale

/** What the override sheet opened from another tab has to show. */
sealed interface CustomizeLoad {
    /** The entity list has not arrived yet: show nothing, decide nothing. */
    data object Loading : CustomizeLoad

    /** The entity left (or never existed): the sheet closes. */
    data object Gone : CustomizeLoad

    data class Ready(val card: CardUi, val rooms: List<Area>) : CustomizeLoad
}

/** The override sheet for one entity, opened from a tab that does not own it (Security). */
class CustomizeViewModel(
    private val source: EntitySource,
    private val labels: LabelText,
    private val history: HistoryClient = HistoryClient.None,
) : ViewModel() {
    /** [id]'s last 24 hours, for the mini curve in its sheet; null when it has no history (history entry points spec). */
    suspend fun trend(id: String): HistoryTrend? = source.entities.first()[id]?.let { history.trend24h(it) }

    private val editor = OverrideEditor(source)

    fun load(id: String): Flow<CustomizeLoad> = combine(source.entities, source.states(), source.areas, labels.updates) { entities, states, areas, _ ->
        when {
            entities.isEmpty() -> CustomizeLoad.Loading
            else -> HomeUiBuilder.cardFor(entities, states, areas, id, systemLocale(), labels, history.available.value)
                ?.let {
                    val occupied = entities.values.mapTo(mutableSetOf()) { e -> e.area }
                    CustomizeLoad.Ready(it, areas.filter { a -> a.id != UNASSIGNED_AREA && a.id in occupied })
                }
                ?: CustomizeLoad.Gone
        }
    }

    /** [onFailed] runs if the write fails; the sheet is already closed by then, so the caller's screen reports it. */
    fun save(id: String, newRooms: List<Area>, override: UiOverride, onFailed: () -> Unit) {
        viewModelScope.launch { if (!editor.customize(id, newRooms, override)) onFailed() }
    }

    /** The control sheet opened from another screen sends through the same source as Home. */
    fun send(id: String, command: Command) {
        viewModelScope.launch { source.send(id, command) }
    }
}
