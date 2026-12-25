package cv.toolkit.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SensorsOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.device.SensorBoard
import cv.toolkit.device.SensorKind
import cv.toolkit.device.fixedText
import cv.toolkit.device.sensorNote
import cv.toolkit.device.sensorWord
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Sparkline
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.theme.extendedColors

private val axes = listOf("X", "Y", "Z")

@Composable
fun SensorDashboardScreen(navController: NavController) {
    val context = LocalContext.current
    val board = remember { SensorBoard(context) }
    WhileVisible(board) { board.read() }

    ToolPage(
        title = stringResource(R.string.sensor_dashboard_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(board.readings.isNotEmpty()) { sensorReport(board) } },
    ) {
        if (board.available.isEmpty()) {
            EmptyState(Icons.Filled.SensorsOff, "No sensors", message = "This device has none of the sensors this page can read.")
            return@ToolPage
        }
        for (kind in board.available) SensorCard(kind, board)
        if (board.missing.isNotEmpty()) {
            SectionCard(title = "Not on this phone") {
                Text(board.missing.joinToString(", ") { it.label }, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SensorCard(kind: SensorKind, board: SensorBoard) {
    val reading = board.readings[kind]
    val word = reading?.let { sensorWord(kind, it.values, board.maximumRange(kind)) }
    SectionCard(
        title = kind.label,
        trailing = { if (word != null) StatusBadge(word, if (kind == SensorKind.MAGNETOMETER && word != "Normal") extendedColors.warning else extendedColors.info) },
    ) {
        if (reading == null) {
            HintText(if (kind == SensorKind.PROXIMITY) "Cover the top of the screen to wake this sensor." else "Waiting for the first reading.")
            return@SectionCard
        }
        if (kind.hasAxes) {
            InfoRows(axes.zip(reading.values).map { (axis, value) -> axis to "${fixedText(value.toDouble(), 2)} ${kind.unit}".trim() })
        } else {
            Metric(kind.valueName, fixedText(reading.values[0].toDouble(), if (kind == SensorKind.PRESSURE) 1 else 0), unit = kind.unit)
        }
        sensorNote(kind, reading.values)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        // The rotation's strength has no meaning, and a proximity sensor mostly knows two values.
        if (kind != SensorKind.ROTATION && kind != SensorKind.PROXIMITY && reading.history.size > 2) Sparkline(reading.history, Modifier.fillMaxWidth())
        board.model(kind)?.let { HintText(it) }
    }
}

private val SensorKind.valueName: String
    get() = when (this) {
        SensorKind.LIGHT -> "Brightness"
        SensorKind.PROXIMITY -> "Distance"
        else -> "Air pressure"
    }

private fun sensorReport(board: SensorBoard): String = resultReport(
    "Sensors",
    board.available.map { kind ->
        val reading = board.readings[kind]
        kind.label to reading?.let { now ->
            val figures = now.values.take(if (kind.hasAxes) 3 else 1).joinToString(" / ") { fixedText(it.toDouble(), 2) }
            listOfNotNull("$figures ${kind.unit}".trim(), sensorWord(kind, now.values, board.maximumRange(kind))).joinToString(", ")
        }
    } + ("Not on this phone" to board.missing.joinToString(", ") { it.label }),
)
