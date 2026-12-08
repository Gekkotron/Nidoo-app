package com.gekkotron.nidoo.designsystem.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gekkotron.nidoo.designsystem.NidooDimens
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.icons.NidooGlyph
import com.gekkotron.nidoo.designsystem.icons.StaticIcon

/** What a sheet's mini curve draws: the values in time order, as a line or as steps (binary sensors). */
data class SparkSeries(val values: List<Double>, val step: Boolean)

/** Tag of the fixed-height box shown while a trend loads. */
const val TREND_PLACEHOLDER_TAG = "history-trend-placeholder"

private val SparkHeight = 40.dp
private val StripShape = RoundedCornerShape(12.dp)

/**
 * The sparkline's vertices in a [width] × [height] box: samples evenly spread across the width, the highest value at
 * the top, a flat series in the middle. [step] holds each value until the next sample. Fewer than two values: none.
 */
internal fun sparklinePoints(values: List<Double>, width: Float, height: Float, step: Boolean): List<Offset> {
    if (values.size < 2) return emptyList()
    val lo = values.min()
    val hi = values.max()
    val dx = width / (values.size - 1)
    val y = { v: Double -> if (hi == lo) height / 2f else (height * (1 - (v - lo) / (hi - lo))).toFloat() }
    val out = ArrayList<Offset>(if (step) values.size * 2 - 1 else values.size)
    values.forEachIndexed { i, v ->
        val x = dx * i
        if (step && i > 0) out += Offset(x, y(values[i - 1]))
        out += Offset(x, y(v))
    }
    return out
}

/** A bare curve, no axes or touch: the shape of the last hours at a glance. */
@Composable
fun Sparkline(series: SparkSeries, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 2.dp.toPx()
        // Inset by half the stroke so the top and bottom of the line are not clipped.
        val points = sparklinePoints(series.values, size.width, size.height - stroke, series.step)
        if (points.isEmpty()) return@Canvas
        val path = Path().apply {
            moveTo(points[0].x, points[0].y + stroke / 2)
            for (i in 1 until points.size) lineTo(points[i].x, points[i].y + stroke / 2)
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * A sheet's "last 24 hours" strip: [label] over a sparkline, the whole strip opening the full chart. [load] runs once
 * per [key]; a fixed-height placeholder holds the space meanwhile, and a null answer (no history, nothing recorded,
 * service down) removes the strip.
 */
@Composable
fun HistoryTrendStrip(
    key: Any,
    load: suspend () -> SparkSeries?,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by produceState<TrendLoad>(TrendLoad.Loading, key) { value = load()?.let(TrendLoad::Ready) ?: TrendLoad.None }
    when (val s = state) {
        TrendLoad.None -> Unit
        TrendLoad.Loading -> Box(
            modifier.fillMaxWidth().height(SparkHeight + 36.dp).clip(StripShape).background(NidooTheme.colors.card).testTag(TREND_PLACEHOLDER_TAG),
        )
        is TrendLoad.Ready -> Column(
            modifier
                .fillMaxWidth()
                .clip(StripShape)
                .background(NidooTheme.colors.card)
                .clickable(role = Role.Button, onClick = onClick)
                .clearAndSetSemantics { this.contentDescription = contentDescription; role = Role.Button }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = NidooTheme.type.label, color = NidooTheme.colors.contentMuted)
            Sparkline(s.series, NidooTheme.colors.water, Modifier.fillMaxWidth().height(SparkHeight))
        }
    }
}

/** The chart-icon History button beside a sheet's title. */
@Composable
fun HistoryIconButton(onClick: () -> Unit, contentDescription: String, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(NidooDimens.minTouch).semantics { this.contentDescription = contentDescription }) {
        StaticIcon(NidooGlyph.TREND, modifier = Modifier.size(24.dp))
    }
}

private sealed interface TrendLoad {
    data object Loading : TrendLoad
    data object None : TrendLoad
    data class Ready(val series: SparkSeries) : TrendLoad
}
