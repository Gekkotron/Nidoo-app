package com.gekkotron.nidoo.feature.widget.ui

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import com.gekkotron.nidoo.feature.widget.R
import com.gekkotron.nidoo.feature.widget.TileActions
import com.gekkotron.nidoo.feature.widget.model.TileIcon
import com.gekkotron.nidoo.feature.widget.model.TileSnapshot
import com.gekkotron.nidoo.feature.widget.model.TileStatus
import com.gekkotron.nidoo.feature.widget.model.WidgetCommand
import com.gekkotron.nidoo.model.Kind

@Composable
/** [showTime]: there is no footer (one row), so a fresh tile carries the widget's last refresh time itself. */
internal fun Tile(tile: TileSnapshot?, state: WidgetUiState, actions: WidgetActions, style: TileStyle, showTime: Boolean, modifier: GlanceModifier) {
    val context = LocalContext.current
    val status = tile?.effectiveStatus(state.now)
    val dim = tile == null || tile.isStale(state.now) || !tile.available
    val on = tile?.isOn(state.now) == true
    val text = when {
        tile == null -> "—"
        status == TileStatus.REMOVED -> context.getString(R.string.widget_removed)
        status == TileStatus.PENDING -> "…"
        else -> {
            val locale = context.resources.configuration.locales[0]
            val value = TileText.of(context, tile.value, locale)
            // A stale value says when it was last live, so a cached tile is not read as the current state. The refresh
            // time of a one-row widget is never later than the value itself: a refresh that heard nothing keeps the value.
            val at = if (tile.isStale(state.now)) tile.updatedAt else state.lastFresh?.takeIf { showTime }?.let { minOf(it, tile.updatedAt ?: it) }
            val since = at?.let { TileText.since(it, state.now, locale) }
            since?.let { "$value · $it" } ?: value
        }
    }
    val tap = tile?.let { actions.tap(TileActions.forTap(it, state.armMode)) } ?: actions.openApp()
    val valueColor = when {
        on -> Palette.contentOn
        dim -> Palette.dim
        else -> Palette.content
    }
    val nameColor = if (on) Palette.mutedOn else if (dim) Palette.dim else Palette.muted
    val iconColor = if (on) Palette.iconOn else if (dim) Palette.dim else Palette.icon
    val surface = if (on) R.drawable.widget_tile_on else R.drawable.widget_tile
    val chip = if (on) R.drawable.widget_chip_on else R.drawable.widget_chip
    val name = tile?.name ?: "—"
    val coverButtons = style.coverButtons && tile != null && tile.kind == Kind.COVER && status != TileStatus.REMOVED

    Row(
        modifier.background(ImageProvider(surface)).padding(horizontal = style.padding).clickable(tap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconChip(iconRes(tile?.icon), chip, iconColor, chipSize = style.chip, iconSize = style.icon)
        Spacer(GlanceModifier.width(style.iconGap))
        Column(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            val value = TextStyle(color = valueColor, fontWeight = FontWeight.Bold, fontSize = style.valueSize)
            val label = TextStyle(color = nameColor, fontSize = style.nameSize)
            if (style.valueFirst) {
                Text(text, maxLines = 1, style = value)
                Text(name, maxLines = 1, style = label)
            } else {
                Text(name, maxLines = 1, style = label)
                Text(text, maxLines = 1, style = value)
            }
        }
        if (status == TileStatus.FAILED) {
            Spacer(GlanceModifier.width(6.dp))
            Box(GlanceModifier.size(18.dp).background(ImageProvider(R.drawable.widget_badge)), contentAlignment = Alignment.Center) {
                Text("!", style = TextStyle(color = Palette.onError, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center))
            }
        }
        if (coverButtons && tile != null) {
            Spacer(GlanceModifier.width(8.dp))
            CoverButtons(tile, actions)
        }
    }
}

@Composable
internal fun IconChip(@DrawableRes icon: Int, @DrawableRes chip: Int, tint: ColorProvider, chipSize: Dp, iconSize: Dp) {
    Box(GlanceModifier.size(chipSize).background(ImageProvider(chip)), contentAlignment = Alignment.Center) {
        Image(ImageProvider(icon), contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = GlanceModifier.size(iconSize))
    }
}

@Composable
private fun CoverButtons(tile: TileSnapshot, actions: WidgetActions) {
    val context = LocalContext.current
    val buttons = listOf(
        WidgetCommand.Open to R.string.widget_cover_open,
        WidgetCommand.Stop to R.string.widget_cover_stop,
        WidgetCommand.Close to R.string.widget_cover_close,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        buttons.forEachIndexed { i, (command, label) ->
            if (i > 0) Spacer(GlanceModifier.width(4.dp))
            Box(
                GlanceModifier.background(ImageProvider(R.drawable.widget_pill)).padding(horizontal = 10.dp, vertical = 6.dp)
                    .clickable(actions.tap(TileActions.coverButton(tile, command))),
                contentAlignment = Alignment.Center,
            ) {
                Text(context.getString(label), maxLines = 1, style = TextStyle(color = Palette.content, fontWeight = FontWeight.Medium, fontSize = 12.sp))
            }
        }
    }
}

private fun iconRes(icon: TileIcon?): Int = when (icon) {
    TileIcon.LIGHT -> R.drawable.ic_widget_light
    TileIcon.SWITCH -> R.drawable.ic_widget_switch
    TileIcon.COVER -> R.drawable.ic_widget_cover
    TileIcon.CLIMATE -> R.drawable.ic_widget_climate
    TileIcon.TEMPERATURE -> R.drawable.ic_widget_temperature
    TileIcon.ALARM -> R.drawable.ic_widget_alarm
    TileIcon.BUTTON -> R.drawable.ic_widget_button
    TileIcon.MEDIA -> R.drawable.ic_widget_media
    TileIcon.SENSOR, null -> R.drawable.ic_widget_sensor
}
