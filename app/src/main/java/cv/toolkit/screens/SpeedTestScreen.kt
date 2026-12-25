package cv.toolkit.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.SpeedTestSetup
import cv.toolkit.data.SpeedTestTargetsManager
import cv.toolkit.network.Quality
import cv.toolkit.network.SpeedDirection
import cv.toolkit.network.SpeedState
import cv.toolkit.network.SpeedTest
import cv.toolkit.network.TestTarget
import cv.toolkit.network.builtInTargets
import cv.toolkit.network.formatLatency
import cv.toolkit.network.speedFigure
import cv.toolkit.network.speedScale
import cv.toolkit.network.speedVerdict
import cv.toolkit.service.SpeedTestService
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChartLine
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.Gauge
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SimpleLineChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
fun SpeedTestScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by SpeedTest.state.collectAsState()

    var setup by remember { mutableStateOf(SpeedTestTargetsManager.loadSetup(context)) }
    var customTargets by remember { mutableStateOf(SpeedTestTargetsManager.load(context)) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val targets = builtInTargets + customTargets
    val target = targets.firstOrNull { it.name == setup.target } ?: targets.first()

    fun change(next: SpeedTestSetup) {
        setup = next
        SpeedTestTargetsManager.saveSetup(context, next)
    }

    fun changeTargets(next: List<TestTarget>, selected: TestTarget) {
        customTargets = next
        SpeedTestTargetsManager.save(context, next)
        change(setup.copy(target = selected.name))
    }

    fun start() {
        if (setup.background) SpeedTestService.start(context, target, setup.direction, setup.threads)
        else scope.launch { SpeedTest.run(target, setup.direction, setup.threads) }
    }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Without notifications the test still runs, only without its figures on show.
        context.askToKeepRunning()
    }

    LaunchedEffect(Unit) { if (setup.autoStart && !SpeedTest.state.value.running) start() }

    ToolPage(
        title = stringResource(R.string.speed_test_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(enabled = state.bytes > 0) { report(state) } },
    ) {
        SectionCard {
            PillTabs(
                options = SpeedDirection.entries,
                selected = if (state.running) state.direction else setup.direction,
                onSelect = { change(setup.copy(direction = it)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.running,
            ) { it.label }
            SpeedGauge(state)
            RunButton("Start", state.running, ::start, SpeedTest::stop, icon = Icons.Filled.PlayArrow)
        }
        state.problem?.let { ErrorCard(it) }
        if (state.bytes > 0) {
            if (!state.running) {
                val verdict = speedVerdict(state.averageMbps, state.direction)
                val level = when (verdict.quality) {
                    Quality.GOOD -> CheckLevel.GOOD
                    Quality.FAIR -> CheckLevel.INFO
                    Quality.POOR -> CheckLevel.WARNING
                }
                VerdictCard(level, "${verdict.word} ${state.direction.label.lowercase()}", verdict.meaning)
            }
            StatGrid(statsOf(state))
            if (state.history.size > 2) {
                SectionCard(title = "Speed over time") {
                    val points = state.history.mapIndexed { i, value ->
                        val second = state.elapsedMs / 1000 - (state.history.lastIndex - i)
                        ChartPoint(clockText(second.coerceAtLeast(0)), value)
                    }
                    SimpleLineChart(
                        lines = listOf(ChartLine(state.direction.label, points, extendedColors.chart[0])),
                        yAxisLabel = "Mbps",
                        height = 160.dp,
                        valueFormat = { speedFigure(it) },
                    )
                }
            }
        }
        SectionCard(
            title = "Setup",
            trailing = {
                if (target in customTargets) {
                    IconButton(onClick = { changeTargets(customTargets - target, builtInTargets.first()) }, enabled = !state.running) {
                        Icon(Icons.Filled.Delete, "Delete ${target.name}", Modifier.size(20.dp))
                    }
                }
                IconButton(onClick = { adding = true }, enabled = !state.running) {
                    Icon(Icons.Filled.Add, "Add a server", Modifier.size(20.dp))
                }
            },
        ) {
            if (setup.direction == SpeedDirection.UPLOAD) {
                HintText("Uploads go to Cloudflare's speed test, at the data centre nearest to you.")
            } else {
                SelectField(
                    label = "Download from",
                    options = targets,
                    selected = target,
                    onSelect = { change(setup.copy(target = it.name)) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.running,
                    optionSupporting = { it.url.toHttpUrlOrNull()?.host },
                    optionLabel = { it.name },
                )
            }
            AppSlider(
                label = "Threads",
                value = setup.threads.toFloat(),
                onValueChange = { setup = setup.copy(threads = it.roundToInt()) },
                valueText = "${setup.threads}",
                valueRange = 1f..32f,
                steps = 30,
                enabled = !state.running,
                onValueChangeFinished = { change(setup) },
            )
            SwitchRow(
                title = "Run in the background",
                checked = setup.background,
                onCheckedChange = { on ->
                    change(setup.copy(background = on))
                    if (on) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            context.askToKeepRunning()
                        }
                    }
                },
                subtitle = "Goes on after you leave, with the speed in a notification",
                enabled = !state.running,
            )
            SwitchRow(
                title = "Start by itself",
                checked = setup.autoStart,
                onCheckedChange = { change(setup.copy(autoStart = it)) },
                subtitle = "Begins as soon as you open this page",
            )
            HintText("A test runs until you stop it and can use a lot of data.")
        }
    }

    if (adding) {
        AddTargetDialog(
            taken = targets.map { it.name },
            onDismiss = { adding = false },
            onAdd = {
                changeTargets(customTargets + it, it)
                adding = false
            },
        )
    }
}

/** The speed right now, or the average once the test is over. */
@Composable
private fun SpeedGauge(state: SpeedState) {
    val speed = if (state.running) state.currentMbps else state.averageMbps
    val scale = speedScale(maxOf(state.peakMbps, speed))
    val label = when {
        state.running && state.bytes == 0L -> "Connecting"
        state.running -> "Now"
        state.bytes > 0 -> "Average ${state.direction.label.lowercase()}"
        else -> "Ready"
    }
    // The ends of the arc stop short of the bottom, and the scale stands under them.
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy((-20).dp), Alignment.CenterHorizontally) {
        Gauge((speed / scale).toFloat()) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (state.bytes > 0) speedFigure(speed) else "–", style = NumberText.Hero, maxLines = 1)
            Text("Mbps", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.width(192.dp), Arrangement.SpaceBetween) {
            listOf("0", "$scale").forEach {
                Text(
                    it,
                    Modifier.width(48.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun statsOf(state: SpeedState): List<Stat> = listOf(
    Stat("Average", "${speedFigure(state.averageMbps)} Mbps"),
    Stat("Fastest second", "${speedFigure(state.peakMbps)} Mbps"),
    Stat("Latency", formatLatency(state.idleLatencyMs), note = "Before the test"),
    Stat("Latency under load", formatLatency(state.busyLatencyMs), note = loadNote(state.idleLatencyMs, state.busyLatencyMs)),
    Stat("Data used", formatByteSize(state.bytes)),
    Stat("Time", clockText(state.elapsedMs / 1000)),
)

/** A router with too large a buffer makes calls and games stutter as soon as somebody downloads. */
internal fun loadNote(idleMs: Double?, busyMs: Double?): String? = when {
    idleMs == null || busyMs == null -> null
    busyMs - idleMs < 30 -> "Good, calls stay smooth"
    busyMs - idleMs < 100 -> "Fair, calls may stutter"
    else -> "Poor, calls will stutter"
}

@Composable
private fun AddTargetDialog(taken: List<String>, onDismiss: () -> Unit, onAdd: (TestTarget) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var userAgent by rememberSaveable { mutableStateOf("") }
    var pressed by rememberSaveable { mutableStateOf(false) }
    val nameError = when (name.trim()) {
        "" -> "Enter a name"
        in taken -> "This name is already used"
        else -> null
    }
    val address = url.trim().let { if ("://" in it) it else "https://$it" }
    val urlError = if (address.toHttpUrlOrNull() == null) "Enter the web address of a large file" else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Name") },
                    placeholder = { Text("My server") },
                    supportingText = nameError?.takeIf { pressed }?.let { { Text(it) } },
                    isError = pressed && nameError != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                AppTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("File address") },
                    placeholder = { Text("https://example.com/1GB.bin") },
                    supportingText = urlError?.takeIf { pressed }?.let { { Text(it) } },
                    isError = pressed && urlError != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                )
                AppTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("User agent") },
                    supportingText = { Text("Optional, for servers that only answer browsers") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    pressed = true
                    if (nameError == null && urlError == null) onAdd(TestTarget(name.trim(), address, userAgent.trim()))
                },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks Android not to pause the app in the background, unless that is already settled. */
@SuppressLint("BatteryLife") // The user switched on a test that has to run with the screen off.
private fun Context.askToKeepRunning() {
    val power = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
    if (power.isIgnoringBatteryOptimizations(packageName)) return
    try {
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", packageName, null)))
    } catch (_: ActivityNotFoundException) {
        // Some phones have no such setting. The test then runs as long as the system allows.
    }
}

private fun report(state: SpeedState): String = resultReport(
    heading = "${state.direction.label} speed test",
    rows = listOf("Server" to state.server) + statsOf(state).map { it.label to it.value },
)
