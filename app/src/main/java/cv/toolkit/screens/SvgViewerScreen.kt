package cv.toolkit.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.SvgDecoder
import cv.toolkit.R
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.checkSvg
import cv.toolkit.imaging.checkerboard
import cv.toolkit.imaging.describeImageProblem
import cv.toolkit.imaging.formatBytes
import cv.toolkit.imaging.formatSvg
import cv.toolkit.imaging.imageWork
import cv.toolkit.imaging.queryFile
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.svgAttribute
import cv.toolkit.imaging.svgSizeText
import cv.toolkit.imaging.withSvgAttribute
import cv.toolkit.imaging.withSvgElement
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SelectSheet
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.copyText
import cv.toolkit.ui.components.shareText
import cv.toolkit.ui.theme.MonoText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

private enum class SvgView(val label: String) { CODE("Code"), SPLIT("Split"), PREVIEW("Preview") }

private class SvgSample(val name: String, val code: String)

private const val STARTER = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200" width="200" height="200">
  <rect width="200" height="200" fill="#f0f0f0" />
  <circle cx="100" cy="100" r="80" fill="#4CAF50" opacity="0.8" />
  <text x="100" y="108" text-anchor="middle" font-size="24" fill="white">SVG</text>
</svg>"""

private val templates = listOf(
    SvgSample(
        "Blank canvas",
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200" width="200" height="200">
</svg>""",
    ),
    SvgSample(
        "Simple icon",
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" width="100" height="100">
  <circle cx="50" cy="50" r="45" fill="#2196F3" />
  <path d="M35 50 L45 60 L65 40" stroke="white" stroke-width="6" fill="none" stroke-linecap="round" stroke-linejoin="round" />
</svg>""",
    ),
    SvgSample(
        "Bar chart",
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 150" width="200" height="150">
  <rect width="200" height="150" fill="#fafafa" rx="8" />
  <line x1="30" y1="10" x2="30" y2="120" stroke="#ccc" stroke-width="1" />
  <line x1="30" y1="120" x2="190" y2="120" stroke="#ccc" stroke-width="1" />
  <rect x="45" y="60" width="20" height="60" fill="#4CAF50" rx="2" />
  <rect x="80" y="40" width="20" height="80" fill="#2196F3" rx="2" />
  <rect x="115" y="80" width="20" height="40" fill="#FF9800" rx="2" />
  <rect x="150" y="30" width="20" height="90" fill="#9C27B0" rx="2" />
</svg>""",
    ),
    SvgSample(
        "Badge",
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 80" width="200" height="80">
  <rect width="200" height="80" rx="10" fill="#555" />
  <rect x="80" width="120" height="80" rx="10" fill="#4CAF50" />
  <rect x="80" width="20" height="80" fill="#4CAF50" />
  <text x="45" y="46" text-anchor="middle" font-size="16" fill="white" font-family="sans-serif">build</text>
  <text x="140" y="46" text-anchor="middle" font-size="16" fill="white" font-family="sans-serif">passing</text>
</svg>""",
    ),
    SvgSample(
        "Loading spinner",
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" width="100" height="100">
  <circle cx="50" cy="50" r="40" stroke="#e0e0e0" stroke-width="8" fill="none" />
  <circle cx="50" cy="50" r="40" stroke="#2196F3" stroke-width="8" fill="none" stroke-dasharray="80 170" stroke-linecap="round">
    <animateTransform attributeName="transform" type="rotate" from="0 50 50" to="360 50 50" dur="1s" repeatCount="indefinite" />
  </circle>
</svg>""",
    ),
)

private val shapes = listOf(
    SvgSample("Rectangle", """<rect x="10" y="10" width="100" height="50" fill="#4CAF50" />"""),
    SvgSample("Circle", """<circle cx="50" cy="50" r="40" fill="#2196F3" />"""),
    SvgSample("Ellipse", """<ellipse cx="50" cy="50" rx="40" ry="25" fill="#FF9800" />"""),
    SvgSample("Line", """<line x1="0" y1="0" x2="100" y2="100" stroke="#000" stroke-width="2" />"""),
    SvgSample("Text", """<text x="10" y="50" font-size="20" fill="#000">Hello</text>"""),
    SvgSample("Path", """<path d="M10 10 L90 10 L50 90 Z" fill="#9C27B0" />"""),
    SvgSample("Polygon", """<polygon points="50,5 20,99 95,39 5,39 80,99" fill="#F44336" />"""),
)

private const val LARGEST_FILE = 2_000_000L

/** Android can't pass longer texts between apps, or keep them for when the app is reopened. */
private const val LONGEST_SHARED = 200_000

private val codeSaver = Saver<MutableState<String>, String>(
    save = { state -> state.value.takeIf { it.length <= LONGEST_SHARED } },
    restore = { mutableStateOf(it) },
)

/** What the checker found out about [code]. */
private class SvgReport(val code: String, val brokenLine: Int?, val details: String)

@Composable
fun SvgViewerScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var code by rememberSaveable(saver = codeSaver) { mutableStateOf(STARTER) }
    var fileName by rememberSaveable { mutableStateOf("image.svg") }
    var view by rememberSaveable { mutableStateOf(SvgView.SPLIT) }
    var showTemplates by remember { mutableStateOf(false) }
    var showSize by remember { mutableStateOf(false) }

    fun tell(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            imageWork { withContext(Dispatchers.IO) { readSvg(context, uri) } }
                .onSuccess { (name, text) ->
                    if (text == null) {
                        tell("That isn't an SVG file, or it is over ${formatBytes(LARGEST_FILE)}.")
                    } else {
                        code = text
                        fileName = name
                    }
                }
                .onFailure { tell(describeImageProblem(it)) }
        }
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = code
        scope.launch {
            imageWork { withContext(Dispatchers.IO) { writeSvg(context, uri, text) } }
                .onSuccess { tell("Saved") }
                .onFailure { tell(describeImageProblem(it)) }
        }
    }
    fun withFileManager(open: () -> Unit) {
        try {
            open()
        } catch (_: ActivityNotFoundException) {
            tell("This phone has no file manager to open.")
        }
    }

    ToolScaffold(
        stringResource(R.string.svg_viewer_title),
        { navController.popBackStack() },
        actions = {
            IconButton(onClick = { withFileManager { opener.launch(arrayOf("*/*")) } }) {
                Icon(Icons.Filled.FileOpen, "Open an SVG file")
            }
            IconButton(onClick = { withFileManager { saver.launch(fileName) } }, enabled = code.isNotBlank()) {
                Icon(Icons.Filled.Save, "Save")
            }
            Box {
                var showMenu by remember { mutableStateOf(false) }
                IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    val hasCode = code.isNotBlank()
                    val fits = hasCode && code.length <= LONGEST_SHARED
                    MenuChoice("Templates", { showMenu = false }) { showTemplates = true }
                    MenuChoice("Size and view box", { showMenu = false }, hasCode) { showSize = true }
                    MenuChoice("Tidy up the code", { showMenu = false }, hasCode) { code = formatSvg(code) }
                    MenuChoice("Copy code", { showMenu = false }, fits) { context.copyText(code, "SVG") }
                    MenuChoice("Share code", { showMenu = false }, fits) { context.shareText(code) }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val report = rememberComputed(Unit, code, settleMs = 300) { describeSvg(it) }.value
        Column(
            Modifier.fillMaxSize().padding(padding).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PillTabs(SvgView.entries, view, onSelect = { view = it }) { it.label }
            if (view != SvgView.PREVIEW) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    shapes.forEach { shape ->
                        SuggestionChip(onClick = { code = withSvgElement(code, shape.code) }, label = { Text(shape.name) })
                    }
                }
                AppTextField(
                    code,
                    onValueChange = { code = it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    textStyle = MonoText.Body,
                    placeholder = { Text("Paste or write SVG code") },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                    ),
                )
            }
            if (view != SvgView.CODE) SvgPreview(report, Modifier.fillMaxWidth().weight(1f))
            when {
                report == null -> Unit
                report.brokenLine != null -> Text(
                    "Line ${report.brokenLine} isn't valid. Check its brackets and quotes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                else -> Hint(report.details)
            }
        }
    }

    if (showTemplates) {
        SelectSheet(
            "Templates",
            templates,
            selected = null,
            onSelect = {
                val before = code
                code = it.code
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val answer = snackbar.showSnackbar("Your code was replaced", "Undo", duration = SnackbarDuration.Short)
                    if (answer == SnackbarResult.ActionPerformed) code = before
                }
            },
            onDismiss = { showTemplates = false },
        ) { it.name }
    }
    if (showSize) SvgSizeDialog(code, onApply = { code = it }, onDismiss = { showSize = false })
}

@Composable
private fun MenuChoice(name: String, close: () -> Unit, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(name) },
        onClick = {
            close()
            onClick()
        },
        enabled = enabled,
    )
}

/** Keeps the last drawing on screen while the code is broken halfway through an edit. */
@Composable
private fun SvgPreview(report: SvgReport?, modifier: Modifier) {
    val context = LocalContext.current
    var drawing by remember { mutableStateOf("") }
    LaunchedEffect(report) {
        if (report == null) drawing = "" else if (report.brokenLine == null) drawing = report.code
    }
    var failed by remember(drawing) { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    AppCard(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .checkerboard()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, change, _ ->
                        zoom = (zoom * change).coerceIn(0.25f, 5f)
                        offset += pan
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            when {
                failed -> Text(
                    "This drawing can't be shown. Check the code.",
                    Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
                drawing.isNotEmpty() -> {
                    val request = remember(drawing) {
                        ImageRequest.Builder(context).data(drawing.toByteArray()).decoderFactory(SvgDecoder.Factory()).build()
                    }
                    AsyncImage(
                        request,
                        "Drawing",
                        Modifier.fillMaxSize().padding(12.dp).graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        },
                        onError = { failed = true },
                        contentScale = ContentScale.Fit,
                    )
                }
            }
            if (zoom != 1f || offset != Offset.Zero) {
                FilledTonalIconButton(
                    onClick = {
                        zoom = 1f
                        offset = Offset.Zero
                    },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(48.dp),
                ) { Icon(Icons.Filled.CenterFocusWeak, "Reset the zoom") }
            }
        }
    }
}

@Composable
private fun SvgSizeDialog(code: String, onApply: (String) -> Unit, onDismiss: () -> Unit) {
    val box = remember { svgAttribute(code, "viewBox")?.trim()?.split(Regex("""[\s,]+""")).orEmpty() }
    var width by rememberSaveable { mutableStateOf(svgAttribute(code, "width").orEmpty()) }
    var height by rememberSaveable { mutableStateOf(svgAttribute(code, "height").orEmpty()) }
    var left by rememberSaveable { mutableStateOf(box.getOrElse(0) { "" }) }
    var top by rememberSaveable { mutableStateOf(box.getOrElse(1) { "" }) }
    var boxWidth by rememberSaveable { mutableStateOf(box.getOrElse(2) { "" }) }
    var boxHeight by rememberSaveable { mutableStateOf(box.getOrElse(3) { "" }) }

    val numbers = listOf(left, top, boxWidth, boxHeight)
    val isEmpty = numbers.all { it.isBlank() }
    val isComplete = numbers.all { it.trim().toDoubleOrNull() != null } &&
        numbers.drop(2).all { it.trim().toDouble() > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Size and view box") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                SizeRow("Width" to width, "Height" to height, onFirst = { width = it }, onSecond = { height = it })
                Text("View box: the part of the drawing that is shown", style = MaterialTheme.typography.bodyMedium)
                SizeRow("Left" to left, "Top" to top, onFirst = { left = it }, onSecond = { top = it })
                SizeRow("Width" to boxWidth, "Height" to boxHeight, onFirst = { boxWidth = it }, onSecond = { boxHeight = it }, isLast = true)
                if (!isEmpty && !isComplete) {
                    Text(
                        "Fill in all four with numbers, or leave all four empty.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    var changed = withSvgAttribute(code, "width", width)
                    changed = withSvgAttribute(changed, "height", height)
                    onApply(withSvgAttribute(changed, "viewBox", numbers.joinToString(" ") { it.trim() }))
                    onDismiss()
                },
                enabled = isEmpty || isComplete,
            ) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SizeRow(
    first: Pair<String, String>,
    second: Pair<String, String>,
    onFirst: (String) -> Unit,
    onSecond: (String) -> Unit,
    isLast: Boolean = false,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(first to onFirst, second to onSecond).forEachIndexed { index, (field, onChange) ->
            AppTextField(
                field.second,
                onChange,
                modifier = Modifier.weight(1f),
                label = { Text(field.first) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = if (isLast && index == 1) ImeAction.Done else ImeAction.Next,
                ),
                singleLine = true,
            )
        }
    }
}

private fun describeSvg(code: String): SvgReport? {
    if (code.isBlank()) return null
    val check = checkSvg(code)
    val count = if (check.elements == 1) "1 element" else "${check.elements} elements"
    val details = listOfNotNull(svgSizeText(code), count, formatBytes(code.toByteArray().size.toLong())).joinToString(" · ")
    return SvgReport(code, check.brokenLine, details)
}

/** Name and code of the file; the code is null when the file is something else or too long to edit. */
private fun readSvg(context: Context, uri: Uri): Pair<String, String?> {
    val resolver = context.contentResolver
    val file = queryFile(resolver, uri)
    if (file.size > LARGEST_FILE) return file.name to null
    val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    return file.name to text?.takeIf { "<svg" in it && it.length <= LARGEST_FILE }
}

private fun writeSvg(context: Context, uri: Uri, code: String) {
    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException()
    stream.bufferedWriter().use { it.write(code) }
}
