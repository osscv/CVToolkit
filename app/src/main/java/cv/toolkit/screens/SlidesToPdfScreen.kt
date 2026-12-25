package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.components.ToolScaffold
import kotlinx.coroutines.launch

private enum class SlideSize(val label: String, val width: Int, val height: Int) {
    WIDE("16:9 widescreen", 1280, 720),
    STANDARD("4:3 standard", 1024, 768),
    A4("A4 landscape", 842, 595),
}

@Composable
fun SlidesToPdfScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var slides by remember { mutableStateOf(emptyList<PageImage>()) }
    var nextId by remember { mutableLongStateOf(0L) }
    var previewing by remember { mutableStateOf(false) }
    var size by rememberSaveable { mutableStateOf(SlideSize.WIDE) }
    var numbers by rememberSaveable { mutableStateOf(false) }
    val run = rememberPdfRun()
    val result = rememberOutput()
    val layout = PageLayout(size.width, size.height, 0, ImageFit.FIT, numbers = numbers)

    LaunchedEffect(slides, layout) {
        result.set(null)
        run.error = null
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) {
            val first = nextId
            nextId += uris.size
            scope.launch {
                val added = pageImagesOf(context, uris, first)
                slides = slides + added
            }
        }
    }
    val choose = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    BackHandler(previewing) { previewing = false }

    ToolScaffold(
        title = if (previewing) "Preview" else stringResource(R.string.slides_to_pdf_title),
        onBack = {
            if (previewing) {
                previewing = false
            } else {
                navController.popBackStack()
            }
        },
        actions = {
            if (!previewing && slides.isNotEmpty()) {
                IconButton(onClick = choose, enabled = !run.running) { Icon(Icons.Filled.AddPhotoAlternate, "Add slides") }
                IconButton(onClick = { previewing = true }) { Icon(Icons.Filled.Visibility, "Preview pages") }
                IconButton(onClick = { slides = emptyList() }, enabled = !run.running) { Icon(Icons.Filled.DeleteSweep, "Remove all slides") }
            }
        },
    ) { padding ->
        if (previewing) {
            PagePreviews(slides, layout, Modifier.fillMaxSize().padding(padding))
            return@ToolScaffold
        }
        val list = rememberLazyListState()
        val reorder = rememberReorderState(list) { from, to ->
            val a = slides.indexOfFirst { it.id == from }
            val b = slides.indexOfFirst { it.id == to }
            if (a < 0 || b < 0 || run.running) false else {
                slides = slides.moved(a, b)
                true
            }
        }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (slides.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        PickCard(Icons.Filled.Slideshow, "Choose slide images", choose, subtitle = "Each one becomes a page")
                        Text(
                            "Export your PowerPoint or Google Slides as images, then convert them to PDF here.",
                            Modifier.padding(horizontal = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            itemsIndexed(slides, key = { _, slide -> slide.id }) { index, slide ->
                PageImageRow(
                    slide,
                    index + 1,
                    reorder,
                    enabled = !run.running,
                    onMove = { step -> slides = slides.moved(index, index + step) },
                    onRotate = { slides = slides.map { if (it.id == slide.id) it.turned() else it } },
                    onRemove = { slides = slides.filter { it.id != slide.id } },
                )
            }
            if (slides.isNotEmpty()) {
                item {
                    SectionCard(title = "Page") {
                        ChipSelector(SlideSize.entries, size, { size = it }, enabled = !run.running) { it.label }
                        SwitchRow(
                            "Slide numbers",
                            numbers,
                            { numbers = it },
                            subtitle = "At the bottom of each page",
                            enabled = !run.running,
                        )
                        PdfRunButton(
                            run,
                            "Create PDF",
                            onClick = {
                                val pages = slides
                                run.start(pages.size) {
                                    val file = buildFile(context, "pdf") { file ->
                                        writeImagesPdf(context, pages, layout, file) { run.done = it }
                                    }
                                    result.set(ToolOutput(file, "slides.pdf", PDF_MIME, countOf(pages.size, "page")))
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
