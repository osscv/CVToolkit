package cv.toolkit.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

data class ChartPoint(val label: String, val value: Float)

data class ChartLine(val label: String, val points: List<ChartPoint>, val color: Color)

// ─── Number formatting ──────────────────────────────────────────────────────

/** 1234567 → "1.2M". For axes and tiles, where the exact figure would not fit. */
fun formatCompact(value: Double): String {
    val size = abs(value)
    val (scaled, suffix) = when {
        size >= 1e12 -> value / 1e12 to "T"
        size >= 1e9 -> value / 1e9 to "B"
        size >= 1e6 -> value / 1e6 to "M"
        size >= 1e4 -> value / 1e3 to "K"
        else -> return formatNumber(value)
    }
    return trimZeros(String.format(Locale.US, if (abs(scaled) >= 100) "%.0f" else "%.1f", scaled)) + suffix
}

/** Grouped digits with at most [decimals] places: 1234.5 → "1,234.5". */
fun formatNumber(value: Double, decimals: Int = 2): String =
    trimZeros(String.format(Locale.US, "%,.${decimals}f", value)).let { if (it == "-0") "0" else it }

/** Axis labels in one unit, with as many decimals as the step needs to keep neighbours apart. */
internal fun formatTicks(ticks: List<Float>): List<String> {
    val top = ticks.maxOf { abs(it) }.toDouble()
    val (unit, suffix) = when {
        top >= 1e12 -> 1e12 to "T"
        top >= 1e9 -> 1e9 to "B"
        top >= 1e6 -> 1e6 to "M"
        top >= 1e4 -> 1e3 to "K"
        else -> 1.0 to ""
    }
    val step = if (ticks.size > 1) abs(ticks[1] - ticks[0]) / unit else 1.0
    val decimals = (0..6).firstOrNull { places ->
        val scaled = step * 10.0.pow(places)
        scaled > 0.9 && abs(scaled - Math.rint(scaled)) < 0.01
    } ?: 2
    return ticks.map { if (it == 0f) "0" else String.format(Locale.US, "%,.${decimals}f", it / unit) + suffix }
}

private fun trimZeros(text: String) = if ('.' in text) text.trimEnd('0').trimEnd('.') else text

// ─── Axis helpers ───────────────────────────────────────────────────────────

/** Round tick values covering [min]..[max], about [count] of them. */
internal fun niceTicks(min: Float, max: Float, count: Int = 4): List<Float> {
    val span = (max - min).takeIf { it > 0f } ?: abs(max).takeIf { it > 0f } ?: 1f
    val raw = span / count
    val magnitude = 10f.pow(floor(log10(raw)))
    val step = magnitude * when {
        raw / magnitude <= 1f -> 1f
        raw / magnitude <= 2f -> 2f
        raw / magnitude <= 2.5f -> 2.5f
        raw / magnitude <= 5f -> 5f
        else -> 10f
    }
    // The small allowance keeps 3.18 on its own tick: as a float, 3.18 / 0.005 is just under 636.
    val first = floor(min / step + 0.001f).toInt()
    val last = ceil(max / step - 0.001f).toInt().coerceAtLeast(first + 1)
    return (first..last).map { it * step }
}

private class ChartStyle(
    val measurer: TextMeasurer,
    val axis: TextStyle,
    val tip: TextStyle,
    val grid: Color,
    val surface: Color,
    val tipBackground: Color,
)

@Composable
private fun rememberChartStyle(): ChartStyle {
    val scheme = MaterialTheme.colorScheme
    return ChartStyle(
        measurer = rememberTextMeasurer(),
        axis = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant),
        tip = MaterialTheme.typography.labelMedium.copy(color = scheme.inverseOnSurface),
        grid = scheme.outlineVariant,
        surface = scheme.surface,
        tipBackground = scheme.inverseSurface,
    )
}

/** Draws as many of [labels] as fit without touching, always including the first and last. */
private fun DrawScope.drawXLabels(labels: List<String>, xAt: (Int) -> Float, y: Float, style: ChartStyle) {
    if (labels.isEmpty()) return
    val last = labels.lastIndex
    fun layout(i: Int) = style.measurer.measure(labels[i], style.axis, maxLines = 1)
    val widest = (0..last step (last / 6).coerceAtLeast(1)).maxOf { layout(it).size.width }
    val span = xAt(last) - xAt(0)
    val slots = (span / (widest + 14.dp.toPx())).toInt().coerceAtLeast(1)
    val step = ceil(last / slots.toFloat()).toInt().coerceAtLeast(1)
    val shown = (last downTo 0 step step).toList()
    shown.forEach { i ->
        val text = layout(i)
        val x = (xAt(i) - text.size.width / 2f).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
        drawText(text, topLeft = Offset(x, y))
    }
}

private class TipRow(val color: Color?, val text: TextLayoutResult)

private fun DrawScope.drawTooltip(x: Float, rows: List<TipRow>, style: ChartStyle) {
    val pad = 10.dp.toPx()
    val dot = 14.dp.toPx()
    val gap = 3.dp.toPx()
    val width = rows.maxOf { it.text.size.width + if (it.color != null) dot else 0f } + pad * 2
    val height = rows.sumOf { it.text.size.height } + gap * (rows.size - 1) + pad * 1.6f
    val offset = 10.dp.toPx()
    val left = if (x + offset + width <= size.width) x + offset else (x - offset - width).coerceAtLeast(0f)
    drawRoundRect(style.tipBackground, Offset(left, 0f), Size(width, height), CornerRadius(10.dp.toPx()))
    var y = pad * 0.8f
    rows.forEach { row ->
        if (row.color != null) {
            drawCircle(row.color, 4.dp.toPx(), Offset(left + pad + 4.dp.toPx(), y + row.text.size.height / 2f))
        }
        drawText(row.text, topLeft = Offset(left + pad + if (row.color != null) dot else 0f, y))
        y += row.text.size.height + gap
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChartLegend(entries: List<Pair<String, Color>>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        entries.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 12.dp, height = 4.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ─── Line chart ─────────────────────────────────────────────────────────────

/** Where each point of [line] sits on the shared x axis made of [labels]. */
private fun positions(line: ChartLine, labels: List<String>, index: Map<String, Int>?): List<Int> = when {
    line.points.size == labels.size -> line.points.indices.toList()
    index != null && line.points.all { it.label in index } -> line.points.map { index.getValue(it.label) }
    else -> line.points.indices.map { it * (labels.size - 1) / (line.points.size - 1).coerceAtLeast(1) }
}

/**
 * Trend over time. Touch or drag across it to read exact values. Series may have gaps: points
 * are lined up by label, not by position. One y axis, so only plot series sharing a unit.
 */
@Composable
fun SimpleLineChart(
    lines: List<ChartLine>,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    yAxisLabel: String? = null,
    height: Dp = 200.dp,
    valueFormat: (Double) -> String = { formatNumber(it) },
) {
    val series = lines.filter { it.points.isNotEmpty() }
    if (series.isEmpty()) return

    val style = rememberChartStyle()
    val labels = remember(series) { series.maxBy { it.points.size }.points.map { it.label } }
    val placed = remember(series) {
        val index = labels.withIndex().associate { (i, label) -> label to i }.takeIf { it.size == labels.size }
        series.map { positions(it, labels, index) }
    }
    val ticks = remember(series) {
        val values = series.flatMap { line -> line.points.map { it.value } }
        niceTicks(values.min(), values.max())
    }
    var selected by remember(series) { mutableStateOf<Int?>(null) }
    var plot by remember { mutableStateOf(Rect.Zero) }
    fun indexAt(x: Float): Int? =
        if (plot.width <= 0f) null
        else ((x - plot.left) / plot.width * (labels.size - 1)).roundToInt().coerceIn(0, labels.lastIndex)

    val summary = series.joinToString(". ", "Line chart. ") {
        "${it.label}: ${valueFormat(it.points.first().value.toDouble())} at ${it.points.first().label}, " +
            "${valueFormat(it.points.last().value.toDouble())} at ${it.points.last().label}"
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (series.size > 1) ChartLegend(series.map { it.label to it.color })
        if (yAxisLabel != null) {
            Text(yAxisLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics { contentDescription = summary }
                .pointerInput(series) {
                    detectTapGestures { tap -> selected = indexAt(tap.x).takeIf { it != selected } }
                }
                .pointerInput(series) {
                    detectHorizontalDragGestures(
                        onDragStart = { selected = indexAt(it.x) },
                        onDragEnd = { selected = null },
                        onDragCancel = { selected = null },
                    ) { change, _ -> selected = indexAt(change.position.x) }
                },
        ) {
            val tickText = formatTicks(ticks).map { style.measurer.measure(it, style.axis) }
            val left = tickText.maxOf { it.size.width } + 8.dp.toPx()
            val lineHeight = tickText.first().size.height
            val area = Rect(
                left = left,
                top = lineHeight / 2f,
                right = size.width - 6.dp.toPx(),
                bottom = size.height - if (showLabels) lineHeight + 8.dp.toPx() else lineHeight / 2f,
            )
            plot = area
            val low = ticks.first()
            val high = ticks.last()
            fun x(i: Int) = area.left + area.width * i / (labels.size - 1).coerceAtLeast(1)
            fun y(value: Float) = area.bottom - area.height * (value - low) / (high - low)

            ticks.forEachIndexed { i, tick ->
                drawLine(style.grid, Offset(area.left, y(tick)), Offset(size.width, y(tick)), 1.dp.toPx())
                val text = tickText[i]
                drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y(tick) - text.size.height / 2f))
            }

            series.forEachIndexed { s, line ->
                val points = line.points.mapIndexed { i, point -> Offset(x(placed[s][i]), y(point.value)) }
                if (points.size > 1) {
                    val path = Path().apply {
                        moveTo(points[0].x, points[0].y)
                        points.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    if (series.size == 1) {
                        val fill = Path().apply {
                            addPath(path)
                            lineTo(points.last().x, area.bottom)
                            lineTo(points.first().x, area.bottom)
                            close()
                        }
                        drawPath(fill, Brush.verticalGradient(listOf(line.color.copy(alpha = 0.22f), line.color.copy(alpha = 0f)), area.top, area.bottom))
                    }
                    drawPath(path, line.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                if (selected == null) marker(points.last(), line.color, style.surface)
            }

            if (showLabels) drawXLabels(labels, ::x, size.height - lineHeight, style)

            selected?.let { at ->
                drawLine(style.axis.color.copy(alpha = 0.6f), Offset(x(at), area.top), Offset(x(at), area.bottom), 1.dp.toPx())
                val rows = mutableListOf(TipRow(null, style.measurer.measure(labels[at], style.tip)))
                series.forEachIndexed { s, line ->
                    val point = line.points.getOrNull(placed[s].indexOf(at)) ?: return@forEachIndexed
                    marker(Offset(x(at), y(point.value)), line.color, style.surface)
                    val value = valueFormat(point.value.toDouble())
                    val text = if (series.size > 1) "${line.label}  $value" else value
                    rows += TipRow(line.color, style.measurer.measure(text, style.tip))
                }
                drawTooltip(x(at), rows, style)
            }
        }
    }
}

private fun DrawScope.marker(center: Offset, color: Color, ring: Color) {
    drawCircle(ring, 6.dp.toPx(), center)
    drawCircle(color, 4.dp.toPx(), center)
}

/** Small line without axes, to sit under a headline figure. */
@Composable
fun Sparkline(values: List<Float>, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    if (values.size < 2) return
    val ring = MaterialTheme.colorScheme.surface
    Canvas(modifier.fillMaxWidth().height(52.dp)) {
        val inset = 6.dp.toPx()
        val low = values.min()
        val span = (values.max() - low).takeIf { it > 0f } ?: 1f
        val points = values.mapIndexed { i, value ->
            Offset(
                inset + (size.width - inset * 2) * i / (values.size - 1),
                size.height - inset - (size.height - inset * 2) * (value - low) / span,
            )
        }
        val path = Path().apply {
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(points.last().x, size.height)
            lineTo(points.first().x, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        marker(points.last(), color, ring)
    }
}

// ─── Bar charts ─────────────────────────────────────────────────────────────

/**
 * Bars for a handful of periods or short categories; tap one for its value. When the names are
 * long, or it is a ranking, this hands over to [RankedBars], where every name can be read.
 */
@Composable
fun SimpleBarChart(
    data: List<ChartPoint>,
    modifier: Modifier = Modifier,
    barColor: Color = MaterialTheme.colorScheme.primary,
    maxBars: Int = 24,
    yAxisLabel: String? = null,
    height: Dp = 200.dp,
    valueFormat: (Double) -> String = { formatNumber(it) },
) {
    if (data.isEmpty()) return
    val items = data.take(maxBars)
    val upright = items.all { it.label.length <= 4 } && items.size <= 12 ||
        items.all { point -> point.label.any(Char::isDigit) && point.label.length <= 10 }
    if (!upright) {
        RankedBars(items, modifier, barColor, valueFormat = valueFormat)
        return
    }

    val style = rememberChartStyle()
    val ticks = remember(items) { niceTicks(minOf(0f, items.minOf { it.value }), maxOf(0f, items.maxOf { it.value })) }
    var selected by remember(items) { mutableStateOf<Int?>(null) }
    var plot by remember { mutableStateOf(Rect.Zero) }
    val top = items.maxBy { it.value }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (yAxisLabel != null) {
            Text(yAxisLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics {
                    contentDescription = "Bar chart, ${items.size} bars. Highest: ${top.label}, ${valueFormat(top.value.toDouble())}"
                }
                .pointerInput(items) {
                    detectTapGestures { tap ->
                        val at = ((tap.x - plot.left) / plot.width * items.size).toInt()
                        selected = at.takeIf { plot.width > 0f && it in items.indices && it != selected }
                    }
                },
        ) {
            val tickText = formatTicks(ticks).map { style.measurer.measure(it, style.axis) }
            val left = tickText.maxOf { it.size.width } + 8.dp.toPx()
            val lineHeight = tickText.first().size.height
            val area = Rect(left, lineHeight / 2f, size.width, size.height - lineHeight - 8.dp.toPx())
            plot = area
            val low = ticks.first()
            val high = ticks.last()
            fun y(value: Float) = area.bottom - area.height * (value - low) / (high - low)

            ticks.forEachIndexed { i, tick ->
                drawLine(style.grid, Offset(area.left, y(tick)), Offset(size.width, y(tick)), 1.dp.toPx())
                val text = tickText[i]
                drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y(tick) - text.size.height / 2f))
            }
            val slot = area.width / items.size
            val barWidth = (slot - 2.dp.toPx()).coerceAtMost(slot * 0.72f).coerceIn(1f, 24.dp.toPx())
            fun center(i: Int) = area.left + slot * (i + 0.5f)
            val radius = CornerRadius(minOf(4.dp.toPx(), barWidth / 2))
            items.forEachIndexed { i, item ->
                val from = y(0f)
                val to = y(item.value)
                val rect = Rect(center(i) - barWidth / 2, minOf(from, to), center(i) + barWidth / 2, maxOf(from, to))
                val rounded = if (item.value >= 0f) {
                    RoundRect(rect, topLeft = radius, topRight = radius)
                } else {
                    RoundRect(rect, bottomLeft = radius, bottomRight = radius)
                }
                val dimmed = selected != null && selected != i
                drawPath(Path().apply { addRoundRect(rounded) }, if (dimmed) barColor.copy(alpha = 0.35f) else barColor)
            }
            drawXLabels(items.map { it.label }, ::center, size.height - lineHeight, style)
            selected?.let { i ->
                drawTooltip(
                    center(i),
                    listOf(
                        TipRow(null, style.measurer.measure(items[i].label, style.tip)),
                        TipRow(barColor, style.measurer.measure(valueFormat(items[i].value.toDouble()), style.tip)),
                    ),
                    style,
                )
            }
        }
    }
}

/** Horizontal bars with the full name and value on each: the readable form for a ranking. */
@Composable
fun RankedBars(
    data: List<ChartPoint>,
    modifier: Modifier = Modifier,
    barColor: Color = MaterialTheme.colorScheme.primary,
    maxBars: Int = Int.MAX_VALUE,
    valueFormat: (Double) -> String = { formatNumber(it) },
) {
    val items = data.take(maxBars)
    val largest = items.maxOfOrNull { abs(it.value) }?.takeIf { it > 0f } ?: 1f
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { item ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(valueFormat(item.value.toDouble()), style = NumberText.Small, color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(Modifier.height(6.dp))
                ProgressBar(abs(item.value) / largest, color = barColor)
            }
        }
    }
}

/** A plain rounded meter from 0 to 1. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, thickness: Dp = 8.dp) {
    Box(
        modifier.fillMaxWidth().height(thickness).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(thickness).clip(CircleShape).background(color))
    }
}

// ─── Donut and gauge ────────────────────────────────────────────────────────

/**
 * Share of a whole, with a legend that carries the figures. More than six slices are folded
 * into "Other", because further hues could not be told apart.
 */
@Composable
fun DonutChart(
    data: List<ChartPoint>,
    modifier: Modifier = Modifier,
    centerLabel: String? = null,
    centerValue: String? = null,
    valueFormat: (Double) -> String = { formatCompact(it) },
) {
    val positive = data.filter { it.value > 0f }
    val total = positive.sumOf { it.value.toDouble() }.takeIf { it > 0 } ?: return
    val slices = if (positive.size <= 6) positive else {
        val sorted = positive.sortedByDescending { it.value }
        sorted.take(5) + ChartPoint("Other", sorted.drop(5).sumOf { it.value.toDouble() }.toFloat())
    }
    val colors = extendedColors.chart
    val summary = slices.joinToString(", ", "Donut chart: ") { "${it.label} ${(it.value / total * 100).roundToInt()}%" }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(128.dp).semantics { contentDescription = summary }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(128.dp)) {
                val thickness = 16.dp.toPx()
                val gap = if (slices.size > 1) 2.dp.toPx() / (size.width / 2) * 57.3f else 0f
                var start = -90f
                slices.forEachIndexed { i, slice ->
                    val sweep = (slice.value / total * 360).toFloat()
                    drawArc(
                        colors[i], start + gap / 2, (sweep - gap).coerceAtLeast(0.5f), false,
                        Offset(thickness / 2, thickness / 2), Size(size.width - thickness, size.height - thickness),
                        style = Stroke(thickness),
                    )
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(centerValue ?: valueFormat(total), style = NumberText.Medium, color = MaterialTheme.colorScheme.onSurface)
                if (centerLabel != null) {
                    Text(centerLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            slices.forEachIndexed { i, slice ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 4.dp, height = 28.dp).clip(CircleShape).background(colors[i]))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            slice.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(valueFormat(slice.value.toDouble()), style = NumberText.Small, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        trimZeros(String.format(Locale.US, "%.1f", slice.value / total * 100)) + "%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Open ring gauge, 0..1, with room for a figure in the middle. */
@Composable
fun Gauge(
    fraction: Float,
    modifier: Modifier = Modifier,
    diameter: Dp = 220.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(500), label = "gauge")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(diameter)) {
            val thickness = 16.dp.toPx()
            val origin = Offset(thickness / 2, thickness / 2)
            val arc = Size(size.width - thickness, size.height - thickness)
            val stroke = Stroke(thickness, cap = StrokeCap.Round)
            drawArc(track, 135f, 270f, false, origin, arc, style = stroke)
            if (shown > 0f) drawArc(color, 135f, 270f * shown, false, origin, arc, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}
