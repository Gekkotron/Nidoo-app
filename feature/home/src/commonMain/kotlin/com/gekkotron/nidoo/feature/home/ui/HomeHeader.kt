package com.gekkotron.nidoo.feature.home.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.contentDescription
import com.gekkotron.nidoo.designsystem.icons.NidooGlyph
import com.gekkotron.nidoo.designsystem.icons.StaticIcon
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.components.ChipItem
import com.gekkotron.nidoo.designsystem.components.LinkPill
import com.gekkotron.nidoo.designsystem.components.RoomChips
import com.gekkotron.nidoo.feature.home.resources.*
import com.gekkotron.nidoo.feature.home.presentation.DashboardScreenState
import com.gekkotron.nidoo.feature.home.presentation.DashboardView
import com.gekkotron.nidoo.feature.home.presentation.HomeUiState
import com.gekkotron.nidoo.feature.home.presentation.RoomCardUi
import com.gekkotron.nidoo.feature.home.presentation.RoomFilter
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import com.gekkotron.nidoo.model.Area

@Composable
internal fun HomeHeader(state: HomeUiState, hour: Int, dashboard: DashboardScreenState = DashboardScreenState(), showGreeting: Boolean = true, room: RoomCardUi? = null, showSearch: Boolean = true, onSwitcherClick: () -> Unit = {}, onPillClick: () -> Unit = {}, onHeroLongClick: () -> Unit = {}, onSearchClick: () -> Unit = {}, onSettingsClick: () -> Unit = {}, voiceEnabled: Boolean = false, onVoiceClick: (() -> Unit)? = null) {
    val haptics = LocalHapticFeedback.current
    val customizeLabel = stringResource(Res.string.action_customize)
    val staleText = stringResource(Res.string.card_stale)
    val searchLabel = stringResource(Res.string.search_open)
    Column(Modifier.padding(top = 8.dp)) {
        if (dashboard.switcherVisible) {
            val house = stringResource(Res.string.dashboard_house)
            val view = dashboard.view
            val title = when {
                view is DashboardView.Shown -> view.ui.name
                view is DashboardView.Loading -> view.name ?: dashboard.entries.firstOrNull { it.id == dashboard.selectedId }?.name ?: "…"
                else -> house
            }
            DashboardSwitcher(title, onSwitcherClick)
        }
        if (showGreeting && room != null) {
            // Inside a room the title is the room and its status takes the weather's place (rooms design §6.4).
            Text(roomName(room), style = NidooTheme.type.display, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("room-title").semantics { heading() })
            Text(roomStatus(room), style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted, modifier = Modifier.testTag("room-status"))
        } else if (showGreeting) Row(verticalAlignment = Alignment.Bottom) {
            Text(greeting(hour), style = NidooTheme.type.display, modifier = Modifier.weight(1f))
            state.hero?.let { hero ->
                Text(
                    cardValueText(hero.value),
                    style = NidooTheme.type.display,
                    // Long-press only, so it must not expose a click action TalkBack would announce as
                    // "double-tap to activate" and then do nothing (spec §5.2); see NidooCard for the same pattern.
                    modifier = Modifier
                        .testTag("hero")
                        .alpha(if (hero.stale) 0.6f else 1f)
                        .pointerInput(Unit) {
                            detectTapGestures(onLongPress = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onHeroLongClick()
                            })
                        }
                        .semantics {
                            onLongClick(label = customizeLabel) { onHeroLongClick(); true }
                            if (hero.stale) stateDescription = staleText
                        },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LinkPill(state.link, onClick = onPillClick)
            Spacer(Modifier.weight(1f))
            if (voiceEnabled && onVoiceClick != null) {
                val voiceLabel = stringResource(Res.string.home_voice_cd)
                // Addressed by class name so :feature:home does not depend on :feature:voice.
                IconButton(onClick = onVoiceClick) {
                    StaticIcon(NidooGlyph.MIC, modifier = Modifier.size(24.dp).semantics { contentDescription = voiceLabel })
                }
            }
            if (showSearch) IconButton(onClick = onSearchClick) {
                StaticIcon(NidooGlyph.SEARCH, modifier = Modifier.size(24.dp).semantics { contentDescription = searchLabel })
            }
            val settingsLabel = stringResource(Res.string.settings_open)
            IconButton(onClick = onSettingsClick) {
                StaticIcon(NidooGlyph.GEAR, modifier = Modifier.size(24.dp).semantics { contentDescription = settingsLabel })
            }
        }
    }
}

@Composable
internal fun HomeChips(state: HomeUiState, inRoom: Boolean, onSelect: (RoomFilter) -> Unit) {
    val all = stringResource(Res.string.chip_all)
    val favorites = stringResource(Res.string.chip_favorites)
    val rooms = stringResource(Res.string.chip_rooms)
    val unassigned = stringResource(Res.string.area_unassigned)
    val hidden = stringResource(Res.string.chip_hidden, state.hiddenCount)
    // Inside a room the row is "‹ Rooms" then every room (rooms design §6.4); elsewhere, and on a
    // dashboard whatever House was left on, the top-level views.
    val back = stringResource(Res.string.chip_back_rooms)
    val items = (if (inRoom) state.roomChips else state.chips).map { chip ->
        val label = chip.label ?: when (chip.filter) {
            RoomFilter.All -> all
            RoomFilter.Favorites -> favorites
            RoomFilter.Rooms -> rooms
            RoomFilter.Hidden -> hidden
            is RoomFilter.Area -> unassigned
        }
        ChipItem(chip.filter.key, label)
    }
    val row = if (inRoom) listOf(ChipItem(RoomFilter.Rooms.key, back)) + items else items
    RoomChips(row, state.selected.key, onSelect = { onSelect(RoomFilter.fromKey(it)) })
}

@Composable
private fun greeting(hour: Int): String = stringResource(
    when (hour) {
        in 5..11 -> Res.string.greeting_morning
        in 12..17 -> Res.string.greeting_afternoon
        else -> Res.string.greeting_evening
    },
)
