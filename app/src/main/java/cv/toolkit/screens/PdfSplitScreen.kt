package cv.toolkit.screens

import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import cv.toolkit.R
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.ToolScaffold
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private enum class SplitMode(val label: String, val help: String) {
    EACH("Each page", "Every page becomes its own PDF. They are saved together in one ZIP file."),
    RANGES("Page range", "Each range becomes one PDF. Several are saved together in one ZIP file."),
    SELECT("Select pages", "Tap the pages to keep. They become one PDF."),
}

@Composable
fun PdfSplitScreen(navController: NavController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val picker = rememberPdfPicker()
    val doc = picker.doc
    val run = rememberPdfRun()
    val result = rememberOutput()
    var mode by rememberSaveable { mutableStateOf(SplitMode.EACH) }
    var rangeText by rememberSaveable { mutableStateOf("") }
    var rangeError by remember { mutableStateOf<String?>(null) }
    var selected by remember(doc) { mutableStateOf(emptySet<Int>()) }

    LaunchedEffect(doc, mode, rangeText, selected) {
        result.set(null)
        run.error = null
        rangeError = null
    }

    fun split() {
        val source = doc ?: return
        val base = fileStem(source.name)
        val parts: List<PdfPart> = when (mode) {
            SplitMode.EACH -> List(source.pageCount) { PdfPart(pageFileName(base, it, source.pageCount), listOf(it)) }
            SplitMode.RANGES -> {
                val ranges = parsePageRanges(rangeText, source.pageCount)
                if (ranges == null) {
                    rangeError = "Use page numbers from 1 to ${source.pageCount}, like 1-3, 5"
                    return
                }
                ranges.map { PdfPart("${base}_p${describePages(it.toList())}.pdf", it.toList()) }
            }
            SplitMode.SELECT -> {
                if (selected.isEmpty()) {
                    run.error = "Tap at least one page first."
                    return
                }
                val pages = selected.sorted()
                listOf(PdfPart("${base}_${countOf(pages.size, "page").replace(' ', '_')}.pdf", pages))
            }
        }
        focus.clearFocus()
        run.start(parts.size) {
            val single = parts.singleOrNull()
            val file = buildFile(context, if (single != null) "pdf" else "zip") { file ->
                splitPdf(context, source, parts, file) { run.done = it }
            }
            val pages = countOf(parts.sumOf { it.pages.size }, "page")
            result.set(
                if (single != null) ToolOutput(file, single.name, PDF_MIME, pages)
                else ToolOutput(file, "${base}_split.zip", "application/zip", countOf(parts.size, "PDF")),
            )
        }
    }

    ToolScaffold(stringResource(R.string.pdf_split_title), { navController.popBackStack() }) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    PdfPickCard(picker, enabled = !run.running)
                    if (doc != null) {
                        SectionCard {
                            ChipSelector(SplitMode.entries, mode, { mode = it }, enabled = !run.running) { it.label }
                            if (mode == SplitMode.RANGES) {
                                AppTextField(
                                    value = rangeText,
                                    onValueChange = { rangeText = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Pages") },
                                    placeholder = { Text("1-3, 5, 8-") },
                                    supportingText = { Text(rangeError ?: "This file has ${countOf(doc.pageCount, "page")}") },
                                    isError = rangeError != null,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { split() }),
                                )
                            }
                            Text(
                                mode.help,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            PdfRunButton(
                                run,
                                if (mode == SplitMode.SELECT) "Extract pages" else "Split",
                                onClick = { split() },
                                unit = if (mode == SplitMode.EACH) "Page" else "File",
                                tone = if (result.output == null) ActionTone.PRIMARY else ActionTone.SECONDARY,
                            )
                        }
                    }
                    run.error?.let { ErrorCard(it) }
                    result.output?.let { OutputFileCard(it) }
                    if (doc != null && mode == SplitMode.SELECT) {
                        SelectionHeader(selected.size, doc.pageCount) { all ->
                            selected = if (all) (0 until doc.pageCount).toSet() else emptySet()
                        }
                    }
                }
            }
            if (doc != null && mode == SplitMode.SELECT) {
                items(doc.pageCount) { index ->
                    SelectablePage(doc, index, index in selected, enabled = !run.running) {
                        selected = if (index in selected) selected - index else selected + index
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionHeader(selected: Int, total: Int, onSelectAll: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$selected of $total selected",
            Modifier.weight(1f).padding(start = 4.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        if (selected < total) {
            TextButton(onClick = { onSelectAll(true) }) { Text("Select all") }
        } else {
            TextButton(onClick = { onSelectAll(false) }) { Text("Select none") }
        }
    }
}

@Composable
private fun SelectablePage(doc: PdfDoc, index: Int, selected: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val shape = MaterialTheme.shapes.small
    Column(
        Modifier
            .clip(shape)
            .toggleable(selected, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .semantics(mergeDescendants = true) { contentDescription = "Page ${index + 1}" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            PdfPagePicture(
                doc,
                index,
                320,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(shape)
                    .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
                description = null,
            )
            if (selected) {
                Surface(
                    Modifier.align(Alignment.TopEnd).padding(6.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Text("${index + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ─── Splitting ──────────────────────────────────────────────────────────────

/** One file to write: its name and the zero-based pages in it. */
internal class PdfPart(val name: String, val pages: List<Int>)

/** Numbers are padded so the files sort in page order: report_p007.pdf of 120. */
internal fun pageFileName(base: String, index: Int, pageCount: Int): String {
    val digits = pageCount.toString().length
    return "${base}_p${String.format(Locale.US, "%0${digits}d", index + 1)}.pdf"
}

/** Copies pages, so text and links stay as they are. More than one part goes into a ZIP. */
internal suspend fun splitPdf(context: Context, doc: PdfDoc, parts: List<PdfPart>, target: File, onPart: (Int) -> Unit) {
    loadWithPdfBox(context, doc.file).use { source ->
        val single = parts.singleOrNull()
        if (single != null) {
            extractPages(source, single.pages).use { it.save(target) }
            return
        }
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            val used = mutableSetOf<String>()
            parts.forEachIndexed { index, part ->
                currentCoroutineContext().ensureActive()
                onPart(index)
                val temp = newWorkFile(context, "pdf")
                try {
                    extractPages(source, part.pages).use { it.save(temp) }
                    zip.putNextEntry(ZipEntry(uniqueName(part.name, used)))
                    temp.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                } finally {
                    temp.delete()
                }
            }
        }
    }
}

/** "a.pdf" again becomes "a (2).pdf": a ZIP can't hold two entries with one name. */
internal fun uniqueName(name: String, used: MutableSet<String>): String {
    var candidate = name
    var number = 2
    while (!used.add(candidate)) {
        candidate = "${name.substringBeforeLast('.')} (${number++}).${name.substringAfterLast('.')}"
    }
    return candidate
}

private fun extractPages(source: PDDocument, pages: List<Int>): PDDocument {
    val target = PDDocument(pdfMemory())
    try {
        for (index in pages) {
            val page = source.getPage(index)
            val copy = target.importPage(page)
            copy.resources = page.resources
            runCatching { detachLinks(copy) }
        }
        return target
    } catch (e: Throwable) {
        target.close()
        throw e
    }
}

/** Links to pages outside this part would pull the whole source document into the file. */
private fun detachLinks(page: PDPage) {
    for (annotation in page.annotations) {
        if (annotation is PDAnnotationLink) {
            val destination = annotation.destination ?: (annotation.action as? PDActionGoTo)?.destination
            if (destination is PDPageDestination) destination.page = null
        }
        annotation.page = null
    }
}
