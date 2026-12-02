package com.gekkotron.nidoo.feature.alerts.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.format.localDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/** [loading] is true only before the first read, so the empty state never flashes. */
data class AlertsUi(
    val filter: AlertChannel? = null,
    val sections: List<DaySection> = emptyList(),
    val loading: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AlertsViewModel(
    private val repository: AlertRepository,
    private val clock: () -> Instant = { Clock.System.now() },
    private val timeZoneId: String? = null,
) : ViewModel() {
    private val filter = MutableStateFlow<AlertChannel?>(null)

    val state: StateFlow<AlertsUi> = filter
        .flatMapLatest { channel ->
            repository.all(channel).map { alerts ->
                AlertsUi(channel, groupByDay(alerts, timeZoneId, localDay(clock().epochSeconds, timeZoneId)), loading = false)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlertsUi())

    fun select(channel: AlertChannel?) {
        filter.value = channel
    }

    /** "Clear all" on this phone only (spec §7.2). */
    fun clearAll() {
        viewModelScope.launch { repository.clearAll() }
    }
}
