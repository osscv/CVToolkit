package cv.toolkit.screens

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.ToolScaffold
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class PageImageFormat(val label: String, val extension: String, val mime: String) {
    PNG("PNG", "png", "image/png"),
    JPEG("JPEG", "jpg", "image/jpeg"),
}

private val dpiChoices = listOf(72, 150, 200, 300)

/** A new one for every tap, so saving the same page twice asks twice. */
private class SaveRequest(val image: ToolOutput)

@Composable
fun PdfToImageScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberPdfPicker()
    val doc = picker.doc
    val run = rememberPdfRun()
    var format by rememberSaveable { mutableStateOf(PageImageFormat.PNG) }
    var quality by rememberSaveable { mutableStateOf(90) }
    var dpi by rememberSaveable { mutableStateOf(150) }
    var images by remember { mutableStateOf(emptyList<ToolOutput>()) }
    var pending by remember { mutableStateOf<SaveRequest?>(null) }
    var savingAll by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }

    fun replaceImages(next: List<ToolOutput>) {
        images.forEach { deleteLater(it.file) }
        images = next
        saveMessage = null
    }
    DisposableEffect(Unit) { onDispose { images.forEach { deleteLater(it.file) } } }
    LaunchedEffect(doc, format, quality, dpi) {
        replaceImages(emptyList())
        run.error = null
    }

    fun save(block: suspend () -> String) {
        scope.launch {
            run.error = null
            try {
                saveMessage = block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                run.error = if (e is ToolException) e.message else "The images couldn't be saved there. Pick another place."
            }
        }
    }

    val saveOne = rememberLauncherForActivityResult(
        remember(pending?.image?.mime) { ActivityResultContracts.CreateDocument(pending?.image?.mime ?: "image/png") },
    ) { uri ->
        val image = pending?.image
        if (uri != null && image != null) save {
            copyToUri(context, image.file, uri)
            "Saved ${image.name}"
        }
    }
    val saveAll = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) save {
            savingAll = true
            try {
                withContext(Dispatchers.IO) {
                    images.forEach { image ->
                        currentCoroutineContext().ensureActive()
                        copyToUri(context, image.file, createInFolder(context, folder, image.name, image.mime))
                    }
                }
                "Saved ${countOf(images.size, "image")}"
            } finally {
                savingAll = false
            }
        }
    }
    // The save dialog opens after the contract above has the type of this image.
    LaunchedEffect(pending) { pending?.let { saveOne.launch(it.image.name) } }

    ToolScaffold(stringResource(R.string.pdf_to_image_title), { navController.popBackStack() }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    PdfPickCard(picker, enabled = !run.running)
                    if (doc != null) {
                        SectionCard {
                            PillTabs(PageImageFormat.entries, format, { format = it }, Modifier.fillMaxWidth(), !run.running) { it.label }
                            if (format == PageImageFormat.JPEG) {
                                AppSlider(
                                    "Quality",
                                    quality.toFloat(),
                                    { quality = it.roundToInt() },
                                    "$quality%",
                                    valueRange = 50f..100f,
                                    enabled = !run.running,
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Resolution", style = MaterialTheme.typography.titleSmall)
                                ChipSelector(dpiChoices, dpi, { dpi = it }, enabled = !run.running) { "$it dpi" }
                            }
                            PdfRunButton(
                                run,
                                "Convert",
                                onClick = {
                                    val chosen = format
                                    val chosenQuality = quality
                                    val chosenDpi = dpi
                                    replaceImages(emptyList())
                                    run.start(doc.pageCount) {
                                        repeat(doc.pageCount) { index ->
                                            val image = renderPageImage(context, doc, index, chosen, chosenQuality, chosenDpi)
                                            images = images + image
                                            run.done = index + 1
                                        }
                                    }
                                },
                                tone = if (images.isEmpty()) ActionTone.PRIMARY else ActionTone.SECONDARY,
                            )
                        }
                    }
                    run.error?.let { ErrorCard(it) }
                    if (images.isNotEmpty() && !run.running) {
                        SectionCard(title = countOf(images.size, "image")) {
                            Text(
                                saveMessage ?: "${fileSizeText(images.sumOf { it.size })} in total",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ActionButton(
                                if (images.size == 1) "Save" else "Save all",
                                {
                                    if (images.size == 1) {
                                        pending = SaveRequest(images[0])
                                    } else {
                                        saveAll.launch(null)
                                    }
                                },
                                Modifier.fillMaxWidth(),
                                icon = Icons.Filled.Save,
                                loading = savingAll,
                            )
                        }
                    }
                }
            }
            if (doc != null) {
                itemsIndexed(images, key = { _, image -> image.file.name }) { index, image ->
                    ImageRow(doc, index, image) { pending = SaveRequest(image) }
                }
            }
        }
    }
}

@Composable
private fun ImageRow(doc: PdfDoc, index: Int, image: ToolOutput, onSave: () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PdfPagePicture(
                doc,
                index,
                160,
                Modifier.size(width = 48.dp, height = 66.dp).clip(MaterialTheme.shapes.extraSmall),
                description = null,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Page ${index + 1}", style = MaterialTheme.typography.titleSmall)
                Text(
                    "${image.note}, ${fileSizeText(image.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onSave) { Icon(Icons.Filled.Save, "Save page ${index + 1}", Modifier.size(20.dp)) }
        }
    }
}

/** Renders one page straight into a file, so only one full-size picture is in memory at a time. */
private suspend fun renderPageImage(
    context: Context,
    doc: PdfDoc,
    index: Int,
    format: PageImageFormat,
    quality: Int,
    dpi: Int,
): ToolOutput {
    var dimensions = ""
    val file = buildFile(context, format.extension) { target ->
        currentCoroutineContext().ensureActive()
        val bitmap = doc.render(index) { _, _ -> dpi / 72f } ?: throw ToolException("Page ${index + 1} can't be shown, so it wasn't converted.")
        dimensions = "${bitmap.width} × ${bitmap.height}"
        val type = if (format == PageImageFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        try {
            target.outputStream().buffered().use { bitmap.compress(type, quality, it) }
        } finally {
            bitmap.recycle()
        }
    }
    val name = pageFileName(fileStem(doc.name), index, doc.pageCount).removeSuffix("pdf") + format.extension
    return ToolOutput(file, name, format.mime, dimensions)
}
