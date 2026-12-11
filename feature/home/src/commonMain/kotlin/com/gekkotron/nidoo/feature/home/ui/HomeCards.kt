package com.gekkotron.nidoo.feature.home.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.feature.home.resources.*
import com.gekkotron.nidoo.feature.home.presentation.CardUi
import com.gekkotron.nidoo.feature.home.presentation.HomeSection
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.ui.semantics.heading
import com.gekkotron.nidoo.model.Command

/** One block of cards: a tile per device, a wide card per group. */
internal fun LazyGridScope.homeCards(
    cards: List<CardUi>,
    cardClick: (CardUi) -> Unit,
    cardLongClick: (CardUi) -> Unit,
    cardForce: (CardUi) -> Unit,
    onSend: (String, Command) -> Unit,
    onSendGroup: (String, Command) -> Unit,
) = items(cards, key = { it.id }, span = { GridItemSpan(if (it.wide) minOf(2, maxLineSpan) else 1) }) { card ->
    val onClick = { cardClick(card) }
    if (card.isGroup) {
        // Group: tap opens the sheet; long-press opens it too for lights, Customize for shutters; the inline buttons drive the group directly.
        GroupCard(
            card,
            onClick = onClick,
            onLongClick = { cardLongClick(card) },
            onSendGroup = onSendGroup,
        )
    } else {
        EntityCard(
            card = card,
            onClick = onClick,
            onLongClick = { cardLongClick(card) },
            onForce = { cardForce(card) },
            onSend = { onSend(card.id, it) },
        )
    }
}

@Composable
internal fun sectionLabel(section: HomeSection): String = stringResource(
    when (section) {
        HomeSection.LIGHTS -> Res.string.section_lights
        HomeSection.SHUTTERS_CLIMATE -> Res.string.section_shutters_climate
        HomeSection.PLUGS_MEDIA -> Res.string.section_plugs_media
        HomeSection.OTHER -> Res.string.section_other
        HomeSection.SENSORS -> Res.string.section_sensors
    },
)

@Composable
internal fun SectionLabel(section: HomeSection) {
    Text(
        sectionLabel(section).uppercase(),
        style = NidooTheme.type.label,
        color = NidooTheme.colors.contentMuted,
        modifier = Modifier.padding(top = 8.dp, start = 2.dp).testTag("section-" + section.name).semantics { heading() },
    )
}
