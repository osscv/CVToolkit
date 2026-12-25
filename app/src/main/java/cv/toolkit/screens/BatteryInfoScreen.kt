package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.device.BatteryReading
import cv.toolkit.device.BatteryState
import cv.toolkit.device.FactGroup
import cv.toolkit.device.decimalText
import cv.toolkit.device.durationText
import cv.toolkit.device.readBattery
import cv.toolkit.ui.components.ChartLine
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.Gauge
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SimpleLineChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private const val READ_EVERY_MS = 3_000L
private const val CHART_POINTS = 60

@Composable
fun BatteryInfoScreen(navController: NavController) {
    val context = LocalContext.current
    var reading by remember { mutableStateOf<BatteryReading?>(null) }
    val power = remember { mutableStateListOf<ChartPoint>() }
    val start = remember { System.nanoTime() }

    WhileVisible {
        while (true) {
            val now = withContext(Dispatchers.IO) { readBattery(context) }
            reading = now
            now.watts?.let { watts ->
                val seconds = (System.nanoTime() - start) / 1_000_000_000
                power += ChartPoint(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60), watts.toFloat())
                if (power.size > CHART_POINTS) power.removeAt(0)
            }
            delay(READ_EVERY_MS)
        }
    }

    ToolPage(
        title = stringResource(R.string.battery_info_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(reading != null) { factsReport("Battery", listOfNotNull(reading?.let(::batteryDetails))) } },
    ) {
        val battery = reading
        if (battery == null) {
            LoadingState()
            return@ToolPage
        }
        LevelCard(battery)
        StatGrid(
            listOf(
                Stat("Health", battery.health ?: "–", color = healthColor(battery.isHealthy)),
                temperatureStat(battery.celsius),
                Stat(if (battery.state == BatteryState.CHARGING) "Charging power" else "Power use", battery.watts?.let { "${decimalText(it, 2)} W" } ?: "–", note = battery.milliamps?.let { "$it mA" }),
                Stat("Charge left", battery.chargeLeftMah?.let { "$it mAh" } ?: "–", note = battery.fullChargeMah?.let { "About $it mAh when full" }),
            ),
        )
        if (power.size > 1) {
            SectionCard(title = if (battery.state == BatteryState.CHARGING) "Charging power" else "Power use") {
                SimpleLineChart(
                    listOf(ChartLine("Power", power.toList(), extendedColors.chart[0])),
                    valueFormat = { "${decimalText(it, 2)} W" },
                )
            }
        }
        batteryDetails(battery).let { InfoRowsCard(it.title, it.facts) }
    }
}

@Composable
private fun LevelCard(battery: BatteryReading) {
    val percent = battery.percent
    val isPlugged = battery.state != BatteryState.DISCHARGING
    val color = when {
        percent == null -> MaterialTheme.colorScheme.primary
        percent <= 15 && !isPlugged -> extendedColors.danger
        percent <= 30 && !isPlugged -> extendedColors.warning
        else -> extendedColors.success
    }
    SectionCard {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Gauge((percent ?: 0) / 100f, diameter = 200.dp, color = color) {
                Text(percent?.let { "$it%" } ?: "–", style = NumberText.Hero)
                Text(battery.state.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            Text(levelSentence(battery), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
    }
}

private fun levelSentence(battery: BatteryReading): String = when {
    battery.millisToFull != null -> "Full in about ${durationText(battery.millisToFull)}."
    battery.millisToEmpty != null -> "Lasts about ${durationText(battery.millisToEmpty)} more."
    battery.state == BatteryState.FULL -> "The battery is full."
    battery.state == BatteryState.CHARGING -> "Charging from ${sourceWords(battery.source)}."
    battery.state == BatteryState.NOT_CHARGING -> "Connected to ${sourceWords(battery.source)}, but the battery isn't filling up."
    battery.percent != null && battery.percent <= 15 -> "Low battery, charge soon."
    battery.state == BatteryState.DISCHARGING -> "Running on battery."
    else -> "The phone doesn't report the battery's state."
}

private fun sourceWords(source: String?): String = when (source) {
    "USB" -> "USB"
    "Wireless charger" -> "a wireless charger"
    "Dock" -> "a dock"
    else -> "a charger"
}

@Composable
private fun healthColor(isHealthy: Boolean?) = when (isHealthy) {
    true -> extendedColors.success
    false -> extendedColors.danger
    null -> null
}

@Composable
private fun temperatureStat(celsius: Double?): Stat {
    if (celsius == null) return Stat("Temperature", "–")
    val (word, color) = when {
        celsius >= 45 -> "Too hot" to extendedColors.danger
        celsius >= 40 -> "Warm" to extendedColors.warning
        celsius <= 0 -> "Too cold" to extendedColors.danger
        celsius < 10 -> "Cold" to extendedColors.warning
        else -> "Normal" to extendedColors.success
    }
    return Stat("Temperature", "${decimalText(celsius)} °C", note = word, color = color)
}

private fun batteryDetails(battery: BatteryReading) = FactGroup(
    "Details",
    listOf(
        "Level" to battery.percent?.let { "$it%" },
        "Status" to battery.state.takeIf { it != BatteryState.UNKNOWN }?.label,
        "Health" to battery.health,
        "Power source" to battery.source,
        "Temperature" to battery.celsius?.let { "${decimalText(it)} °C / ${decimalText(it * 9 / 5 + 32)} °F" },
        "Voltage" to battery.millivolts?.let { "$it mV" },
        "Current" to battery.milliamps?.let { "$it mA" },
        "Average current" to battery.averageMilliamps?.let { "$it mA" },
        "Power" to battery.watts?.let { "${decimalText(it, 2)} W" },
        "Charge left" to battery.chargeLeftMah?.let { "$it mAh" },
        "Energy left" to battery.energyMilliwattHours?.let { "${decimalText(it, 0)} mWh" },
        "Technology" to battery.technology,
        "Charge cycles" to battery.cycles?.toString(),
        "Charge type" to battery.chargeType,
        "Time to full" to battery.millisToFull?.let(::durationText),
        "Time left" to battery.millisToEmpty?.let(::durationText),
    ),
)
