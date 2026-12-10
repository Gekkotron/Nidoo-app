package com.gekkotron.nidoo.feature.automations.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.icons.NidooGlyph
import com.gekkotron.nidoo.designsystem.icons.StaticIcon
import com.gekkotron.nidoo.feature.automations.presentation.RoomMenu
import com.gekkotron.nidoo.feature.automations.resources.Res
import com.gekkotron.nidoo.feature.automations.resources.labels_edit_action
import com.gekkotron.nidoo.feature.automations.resources.rooms_none
import com.gekkotron.nidoo.feature.automations.resources.rooms_title
import org.jetbrains.compose.resources.stringResource

/**
 * A flow's long-press menu, like the web UI's ⋯ menu: the house's rooms with Home's icons, then "No room", one of them
 * checked; a tap moves the flow there. "Edit labels" swaps it for the labels sheet when the hub has labels.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoomMenuSheet(menu: RoomMenu, onPick: (String?) -> Unit, onDismiss: () -> Unit, onEditLabels: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .testTag("room_menu")
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(vertical = 8.dp),
        ) {
            val inset = Modifier.padding(horizontal = 24.dp)
            Text(menu.flowName, style = NidooTheme.type.cardName, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = inset)
            Text(
                stringResource(Res.string.rooms_title),
                style = NidooTheme.type.label,
                color = NidooTheme.colors.contentMuted,
                modifier = inset.semantics { heading() },
            )
            // The bar holds its place so the list does not jump when a move starts.
            Box(Modifier.fillMaxWidth().height(12.dp).then(inset), contentAlignment = Alignment.Center) {
                if (menu.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Column(Modifier.selectableGroup()) {
                menu.rooms.forEach { room ->
                    RoomOptionRow(room.name, room.icon.glyph, room.id == menu.current, !menu.saving, "room_option_${room.id}") {
                        onPick(room.id)
                    }
                }
                RoomOptionRow(stringResource(Res.string.rooms_none), null, menu.current == null, !menu.saving, "room_option_none") {
                    onPick(null)
                }
            }
            menu.error?.let {
                Text(stringResource(it), style = NidooTheme.type.label, color = MaterialTheme.colorScheme.error, modifier = inset.padding(top = 8.dp))
            }
            if (menu.canEditLabels) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(
                    stringResource(Res.string.labels_edit_action),
                    style = NidooTheme.type.body,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(enabled = !menu.saving, role = Role.Button, onClick = onEditLabels)
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                        .testTag("room_menu_labels"),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** One radio row: the room's glyph (none for "No room", keeping the column aligned), its name, the radio. */
@Composable
private fun RoomOptionRow(name: String, glyph: NidooGlyph?, selected: Boolean, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag(tag)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp)) { if (glyph != null) StaticIcon(glyph) }
        Spacer(Modifier.width(16.dp))
        Text(name, style = NidooTheme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        RadioButton(selected = selected, onClick = null, enabled = enabled)
    }
}
