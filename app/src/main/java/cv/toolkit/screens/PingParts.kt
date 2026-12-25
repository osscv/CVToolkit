package cv.toolkit.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cv.toolkit.network.PingStats
import cv.toolkit.network.PingVerdict
import cv.toolkit.network.Quality
import cv.toolkit.network.formatCount
import cv.toolkit.network.formatLoss
import cv.toolkit.network.latencyFigure
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.formatCompact
import cv.toolkit.ui.components.niceTicks
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors

// Shared by the two ping screens.

@Composable
internal fun qualityColor(quality: Quality): Color = when (quality) {
    Quality.GOOD -> extendedColors.success
    Quality.FAIR -> extendedColors.warning
    Quality.POOR -> extendedColors.danger
}

@Composable
internal fun VerdictBadge(verdict: PingVerdict?) {
    if (verdict == null) StatusBadge("Waiting", MaterialTheme.colorScheme.onSurfaceVariant)
    else StatusBadge(verdict.text, qualityColor(verdict.quality))
}

/** Every figure of a run at a glance. It keeps its size, so nothing moves while the numbers change. */
@Composable
internal fun PingFigures(stats: PingStats, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigFigure("Average", latencyFigure(stats.averageMs), stats.averageMs?.let { "ms" }, Modifier.weight(1f))
            BigFigure("Packet loss", if (stats.sent == 0) "–" else formatLoss(stats), null, Modifier.weight(1f))
        }
        RowDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("Minimum", latencyFigure(stats.minMs), Modifier.weight(1f), unit = stats.minMs?.let { "ms" })
            Metric("Maximum", latencyFigure(stats.maxMs), Modifier.weight(1f), unit = stats.maxMs?.let { "ms" })
            Metric("Jitter", latencyFigure(stats.jitterMs), Modifier.weight(1f), unit = stats.jitterMs?.let { "ms" })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("Sent", formatCount(stats.sent), Modifier.weight(1f))
            Metric("Received", formatCount(stats.received), Modifier.weight(1f))
            Metric("Lost", formatCount(stats.lost), Modifier.weight(1f))
        }
    }
}

@Composable
private fun BigFigure(label: String, value: String, unit: String?, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = 4.dp)) {
            Text(value, Modifier.alignByBaseline(), style = NumberText.Large, maxLines = 1)
            if (unit != null) {
                Text(
                    " $unit",
                    Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One packet in the graph. [x] is its number or its time; a null [latencyMs] means it was lost. */
internal data class PingSample(val x: Float, val latencyMs: Double?)

internal class PingLine(val label: String, val samples: List<PingSample>, val color: Color, val dashed: Boolean = false)

/**
 * Latency over time on one axis that starts at zero. A lost packet breaks the line and leaves a
 * cross on the ground, so it cannot be mistaken for a fast or a slow reply.
 */
@Composable
internal fun PingGraph(
    lines: List<PingLine>,
    fromX: Float,
    toX: Float,
    startLabel: String,
    endLabel: String,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp,
    lostColor: Color? = null,
) {
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val shown = lines.map { line -> line to line.samples.filter { it.x in fromX..toX } }
    val slowest = shown.maxOfOrNull { (_, samples) -> samples.maxOfOrNull { it.latencyMs ?: 0.0 } ?: 0.0 } ?: 0.0
    val ticks = niceTicks(0f, slowest.toFloat().coerceAtLeast(1f), 3)
    val lost = shown.sumOf { (_, samples) -> samples.count { it.latencyMs == null } }
    val summary = "Latency graph. Highest ${latencyFigure(slowest)} milliseconds, $lost lost packets."

    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = summary }) {
        val labels = ticks.map { measurer.measure(formatCompact(it.toDouble()), axisStyle) }
        val left = labels.maxOf { it.size.width } + 8.dp.toPx()
        val right = size.width - 4.dp.toPx()
        val top = labels.first().size.height / 2f
        val bottom = size.height - labels.first().size.height - 6.dp.toPx()
        val highest = ticks.last()
        fun yOf(ms: Float) = bottom - (bottom - top) * ms / highest
        fun xOf(x: Float) = left + (right - left) * (if (toX > fromX) (x - fromX) / (toX - fromX) else 1f)

        ticks.forEachIndexed { i, tick ->
            val y = yOf(tick)
            drawLine(gridColor, Offset(left, y), Offset(right, y), 1.dp.toPx())
            drawText(labels[i], axisColor, Offset(left - 8.dp.toPx() - labels[i].size.width, y - labels[i].size.height / 2f))
        }
        val textTop = size.height - labels.first().size.height
        drawText(measurer.measure(startLabel, axisStyle), axisColor, Offset(left, textTop))
        val end = measurer.measure(endLabel, axisStyle)
        drawText(end, axisColor, Offset(right - end.size.width, textTop))

        for ((line, samples) in shown) {
            val path = Path()
            var drawing = false
            samples.forEachIndexed { i, sample ->
                val x = xOf(sample.x)
                if (sample.latencyMs == null) {
                    drawing = false
                    drawCross(Offset(x, bottom), lostColor ?: line.color)
                    return@forEachIndexed
                }
                val y = yOf(sample.latencyMs.toFloat())
                if (drawing) path.lineTo(x, y) else path.moveTo(x, y)
                // A reply between two losses has no line of its own, and the newest one leads the eye.
                val alone = !drawing && samples.getOrNull(i + 1)?.latencyMs == null
                if (alone || i == samples.lastIndex) drawCircle(line.color, 3.dp.toPx(), Offset(x, y))
                drawing = true
            }
            val dashes = if (line.dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) else null
            val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dashes)
            drawPath(path, line.color, style = stroke)
        }
    }
}

private fun DrawScope.drawCross(center: Offset, color: Color) {
    val arm = 3.5.dp.toPx()
    drawLine(color, center - Offset(arm, arm), center + Offset(arm, arm), 2.dp.toPx(), StrokeCap.Round)
    drawLine(color, center + Offset(-arm, arm), center + Offset(arm, -arm), 2.dp.toPx(), StrokeCap.Round)
}

/** "0:42", "12:05", "1:02:40" */
internal fun clockText(seconds: Long): String {
    val tail = (seconds % 60).toString().padStart(2, '0')
    val minutes = seconds / 60 % 60
    return if (seconds >= 3600) "${seconds / 3600}:${minutes.toString().padStart(2, '0')}:$tail" else "$minutes:$tail"
}
