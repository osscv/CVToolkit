package cv.toolkit.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.ToolScaffold
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun PdfMergeScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var docs by remember { mutableStateOf(emptyList<PdfDoc>()) }
    var opening by remember { mutableStateOf(false) }
    var openError by remember { mutableStateOf<String?>(null) }
    var previewing by remember { mutableStateOf(false) }
    val run = rememberPdfRun()
    val result = rememberOutput()

    DisposableEffect(Unit) { onDispose { docs.forEach { it.closeLater() } } }

    fun change(next: List<PdfDoc>) {
        docs = next
        run.error = null
        result.set(null)
    }

    fun add(uris: List<Uri>) {
        scope.launch {
            opening = true
            openError = null
            val failed = mutableListOf<String>()
            for (uri in uris) {
                try {
                    change(docs + PdfDoc.open(context, uri))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed += "${displayNameOf(context, uri) ?: "A file"}: ${describeFileError(e)}"
                }
            }
            openError = failed.joinToString("\n").ifEmpty { null }
            opening = false
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) add(uris)
    }
    val choose = { picker.launch(arrayOf(PDF_MIME)) }

    BackHandler(previewing) { previewing = false }

    ToolScaffold(
        title = if (previewing) "Preview" else stringResource(R.string.pdf_merge_title),
        onBack = {
            if (previewing) {
                previewing = false
            } else {
                navController.popBackStack()
            }
        },
        actions = {
            if (!previewing && docs.isNotEmpty()) {
                IconButton(onClick = { previewing = true }) { Icon(Icons.Filled.Visibility, "Preview pages") }
            }
        },
    ) { padding ->
        if (previewing) {
            MergePreview(docs, Modifier.fillMaxSize().padding(padding))
            return@ToolScaffold
        }
        val list = rememberLazyListState()
        val reorder = rememberReorderState(list) { from, to ->
            val a = docs.indexOfFirst { it.file.name == from }
            val b = docs.indexOfFirst { it.file.name == to }
            if (a < 0 || b < 0 || run.running) false else {
                change(docs.moved(a, b))
                true
            }
        }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (docs.isEmpty()) {
                item {
                    PickCard(
                        Icons.Filled.PictureAsPdf,
                        "Choose PDFs",
                        choose,
                        subtitle = if (opening) "Opening…" else "Pick two or more. They stay on this device.",
                        enabled = !opening,
                    )
                }
            }
            openError?.let { item { ErrorCard(it) } }
            itemsIndexed(docs, key = { _, doc -> doc.file.name }) { index, doc ->
                FileRow(
                    doc,
                    reorder,
                    enabled = !run.running,
                    onRemove = {
                        change(docs - doc)
                        doc.closeLater()
                    },
                    onMove = { step -> change(docs.moved(index, index + step)) },
                )
            }
            if (docs.isNotEmpty()) {
                item {
                    SectionCard {
                        ActionButton(
                            "Add files",
                            choose,
                            Modifier.fillMaxWidth(),
                            ActionTone.SECONDARY,
                            Icons.Filled.Add,
                            enabled = !run.running,
                            loading = opening,
                        )
                        Text(
                            "${countOf(docs.size, "file")}, ${countOf(docs.sumOf { it.pageCount }, "page")}, about ${fileSizeText(docs.sumOf { it.size })}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        PdfRunButton(
                            run,
                            "Merge",
                            onClick = {
                                if (docs.size < 2) {
                                    run.error = "Add at least one more file to merge."
                                } else {
                                    val sources = docs
                                    run.start(sources.size) {
                                        val file = buildFile(context, "pdf") { file -> mergePdfs(context, sources, file) { run.done = it } }
                                        result.set(
                                            ToolOutput(file, "merged.pdf", PDF_MIME, countOf(sources.sumOf { it.pageCount }, "page")),
                                        )
                                    }
                                }
                            },
                            unit = "File",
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
private fun FileRow(doc: PdfDoc, reorder: ReorderState, enabled: Boolean, onRemove: () -> Unit, onMove: (Int) -> Unit) {
    val key = doc.file.name
    AppCard(Modifier.fillMaxWidth().reorderable(reorder, key)) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PdfPagePicture(
                doc,
                0,
                160,
                Modifier.size(width = 42.dp, height = 58.dp).clip(MaterialTheme.shapes.extraSmall),
                description = null,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(doc.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(doc.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(Icons.Filled.Close, "Remove ${doc.name}", Modifier.size(20.dp))
            }
            ReorderHandle(reorder, key, onMoveUp = { onMove(-1) }, onMoveDown = { onMove(1) })
        }
    }
}

/** Every page in the order it will have in the merged file. Only the visible ones are rendered. */
@Composable
private fun MergePreview(docs: List<PdfDoc>, modifier: Modifier = Modifier) {
    val pages = remember(docs) { docs.flatMap { doc -> (0 until doc.pageCount).map { doc to it } } }
    val pager = rememberPagerState { pages.size }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(
            pager,
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 32.dp),
            pageSpacing = 16.dp,
        ) { position ->
            val (doc, page) = pages[position]
            PdfPagePicture(doc, page, 1080, Modifier.fillMaxSize(), paper = false)
        }
        pages.getOrNull(pager.currentPage)?.let { (doc, page) ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("Page ${pager.currentPage + 1} of ${pages.size}", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Page ${page + 1} of ${doc.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
        }
    }
}

/** Joins whole documents, so text, links and form fields stay as they are. */
internal suspend fun mergePdfs(context: Context, docs: List<PdfDoc>, target: File, onFile: (Int) -> Unit) {
    PDFBoxResourceLoader.init(context.applicationContext)
    val merged = PDDocument(pdfMemory())
    // The merged document keeps reading from its sources until it is saved.
    val sources = mutableListOf<PDDocument>()
    try {
        val merger = PDFMergerUtility().apply { isIgnoreAcroFormErrors = true }
        docs.forEachIndexed { index, doc ->
            currentCoroutineContext().ensureActive()
            onFile(index)
            try {
                val source = loadWithPdfBox(context, doc.file)
                sources += source
                merger.appendDocument(merged, source)
            } catch (_: Exception) {
                throw ToolException("“${doc.name}” couldn't be merged. It may be damaged. Remove it and try again.")
            }
        }
        currentCoroutineContext().ensureActive()
        merged.save(target)
    } finally {
        merged.close()
        sources.forEach { runCatching { it.close() } }
    }
}
