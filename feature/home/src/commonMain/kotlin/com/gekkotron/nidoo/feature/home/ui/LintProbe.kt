package com.gekkotron.nidoo.feature.home.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Throwaway: proves CI lint fails on a new issue (ModifierParameter is a warning promoted to error).
@Composable
internal fun LintProbe(enabled: Boolean = true, modifier: Modifier = Modifier) {
    if (enabled) Box(modifier)
}
