package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.ToolScaffold
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class PaperSize(val label: String, val width: Int, val height: Int) {
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792),
    A3("A3", 842, 1191),
    CUSTOM("Custom", 0, 0),
}

private enum class PaperMargin(val label: String, val points: Int) {
    NONE("None", 0),
    SMALL("Small", 18),
    MEDIUM("Medium", 36),
    LARGE("Large", 72),
}

private val customMillimetres = 20.0..2000.0

/** Millimetres typed by the user to points, or null outside the range a printer or viewer can use. */
internal fun millimetresToPoints(text: String): Int? =
    parseDecimal(text)?.takeIf { it in customMillimetres }?.let { (it / 25.4 * 72).roundToInt() }

@Composable
fun ImageToPdfScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var images by remember { mutableStateOf(emptyList<PageImage>()) }
    var nextId by remember { mutableLongStateOf(0L) }
    var cropping by remember { mutableStateOf<PageImage?>(null) }
    var previewing by remember { mutableStateOf(false) }

    var paper by rememberSaveable { mutableStateOf(PaperSize.A4) }
    var customWidth by rememberSaveable { mutableStateOf("210") }
    var customHeight by rememberSaveable { mutableStateOf("297") }
    var landscape by rememberSaveable { mutableStateOf(false) }
    var margin by rememberSaveable { mutableStateOf(PaperMargin.MEDIUM) }
    var fit by rememberSaveable { mutableStateOf(ImageFit.FIT) }
    var quality by rememberSaveable { mutableIntStateOf(85) }

    val run = rememberPdfRun()
    val result = rememberOutput()

    val width = if (paper == PaperSize.CUSTOM) millimetresToPoints(customWidth) else if (landscape) paper.height else paper.width
    val height = if (paper == PaperSize.CUSTOM) millimetresToPoints(customHeight) else if (landscape) paper.width else paper.height
    val layout = if (width == null || height == null) null else PageLayout(width, height, margin.points, fit, quality)

    LaunchedEffect(images, layout) {
        result.set(null)
        run.error = null
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) {
            val first = nextId
            nextId += uris.size
            scope.launch {
                val added = pageImagesOf(context, uris, first)
                images = images + added
            }
        }
    }
    val choose = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    fun back() {
        when {
            cropping != null -> cropping = null
            previewing -> previewing = false
            else -> navController.popBackStack()
        }
    }
    BackHandler(cropping != null || previewing) { back() }

    ToolScaffold(
        title = when {
            cropping != null -> "Crop"
            previewing -> "Preview"
            else -> stringResource(R.string.image_to_pdf_title)
        },
        onBack = { back() },
        actions = {
            if (cropping == null && !previewing && images.isNotEmpty()) {
                IconButton(onClick = choose, enabled = !run.running) { Icon(Icons.Filled.AddPhotoAlternate, "Add images") }
                IconButton(onClick = { previewing = true }, enabled = layout != null) { Icon(Icons.Filled.Visibility, "Preview pages") }
                IconButton(onClick = { images = emptyList() }, enabled = !run.running) { Icon(Icons.Filled.DeleteSweep, "Remove all images") }
            }
        },
    ) { padding ->
        val target = cropping
        if (target != null) {
            CropStep(
                target,
                onApply = { box ->
                    images = images.map { if (it.id == target.id) it.copy(crop = box) else it }
                    cropping = null
                },
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            return@ToolScaffold
        }
        if (previewing && layout != null) {
            PagePreviews(images, layout, Modifier.fillMaxSize().padding(padding))
            return@ToolScaffold
        }

        val list = rememberLazyListState()
        val reorder = rememberReorderState(list) { from, to ->
            val a = images.indexOfFirst { it.id == from }
            val b = images.indexOfFirst { it.id == to }
            if (a < 0 || b < 0 || run.running) false else {
                images = images.moved(a, b)
                true
            }
        }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (images.isEmpty()) {
                item {
                    PickCard(
                        Icons.Filled.AddPhotoAlternate,
                        "Choose images",
                        choose,
                        subtitle = "Each one gets its own page",
                    )
                }
            }
            itemsIndexed(images, key = { _, image -> image.id }) { index, image ->
                PageImageRow(
                    image,
                    index + 1,
                    reorder,
                    enabled = !run.running,
                    onMove = { step -> images = images.moved(index, index + step) },
                    onRotate = { images = images.map { if (it.id == image.id) it.turned() else it } },
                    onRemove = { images = images.filter { it.id != image.id } },
                    onCrop = { cropping = image },
                )
            }
            if (images.isNotEmpty()) {
                item {
                    SectionCard(title = "Page") {
                        ChipSelector(PaperSize.entries, paper, { paper = it }, enabled = !run.running) { it.label }
                        if (paper == PaperSize.CUSTOM) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MillimetreField("Width", customWidth, { customWidth = it }, ImeAction.Next, Modifier.weight(1f))
                                MillimetreField("Height", customHeight, { customHeight = it }, ImeAction.Done, Modifier.weight(1f))
                            }
                        } else {
                            PillTabs(listOf(false, true), landscape, { landscape = it }, Modifier.fillMaxWidth(), !run.running) {
                                if (it) "Landscape" else "Portrait"
                            }
                        }
                        Labelled("Margin") {
                            ChipSelector(PaperMargin.entries, margin, { margin = it }, enabled = !run.running) { it.label }
                        }
                        Labelled("Picture") {
                            PillTabs(ImageFit.entries, fit, { fit = it }, Modifier.fillMaxWidth(), !run.running) { it.label }
                            Text(fit.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        AppSlider(
                            "Quality",
                            quality.toFloat(),
                            { quality = it.roundToInt() },
                            "$quality%",
                            valueRange = 10f..100f,
                            enabled = !run.running,
                        )
                        PdfRunButton(
                            run,
                            "Create PDF",
                            onClick = {
                                if (layout == null) {
                                    run.error = "Enter a page size between 20 and 2000 mm."
                                } else {
                                    val pages = images
                                    run.start(pages.size) {
                                        val file = buildFile(context, "pdf") { file ->
                                            writeImagesPdf(context, pages, layout, file) { run.done = it }
                                        }
                                        result.set(ToolOutput(file, "images.pdf", PDF_MIME, countOf(pages.size, "page")))
                                    }
                                }
                            },
                            tone = if (result.output == null) ActionTone.PRIMARY else ActionTone.SECONDARY,
                        )
                    }
                }
            }
            run.error?.let { item { ErrorCard(it) } }
            result.output?.let { item { OutputFileCard(it) } }
        }
    }
}

@Composable
private fun MillimetreField(label: String, value: String, onChange: (String) -> Unit, action: ImeAction, modifier: Modifier) {
    AppTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(label) },
        suffix = { Text("mm") },
        isError = millimetresToPoints(value) == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = action),
    )
}

/** A choice with its name above it. */
@Composable
internal fun Labelled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        content()
    }
}
