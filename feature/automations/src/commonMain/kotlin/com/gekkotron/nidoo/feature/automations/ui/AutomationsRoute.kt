package com.gekkotron.nidoo.feature.automations.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gekkotron.nidoo.feature.automations.presentation.AutomationsViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AutomationsRoute(
    windowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    viewModel: AutomationsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AutomationsScreen(
        state,
        onChipSelected = viewModel::onChipSelected,
        onToggle = viewModel::onToggle,
        onToastShown = viewModel::onToastShown,
        onSectionSelected = viewModel::onSectionSelected,
        onAlarmTapped = viewModel::onAlarmTapped,
        onEditorTime = viewModel::onEditorTime,
        onEditorDayToggled = viewModel::onEditorDayToggled,
        onEditorName = viewModel::onEditorName,
        onEditorDismissed = viewModel::onEditorDismissed,
        onEditorSave = viewModel::onEditorSave,
        windowInsets = windowInsets,
        onLabelSelected = viewModel::onLabelSelected,
        onLabelPicked = viewModel::onLabelPicked,
        onLabelTurnedAll = viewModel::onLabelTurnedAll,
        onEditLabels = viewModel::onEditLabels,
        onLabelEditorToggled = viewModel::onLabelEditorToggled,
        onLabelEditorDismissed = viewModel::onLabelEditorDismissed,
        onLabelEditorSave = viewModel::onLabelEditorSave,
        onRoomMenu = viewModel::onRoomMenu,
        onRoomPicked = viewModel::onRoomPicked,
        onRoomMenuDismissed = viewModel::onRoomMenuDismissed,
        onRoomMenuEditLabels = viewModel::onRoomMenuEditLabels,
    )
}
