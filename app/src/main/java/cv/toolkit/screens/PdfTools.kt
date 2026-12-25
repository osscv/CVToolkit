package cv.toolkit.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.SectionCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Shared by all PDF tools: opening, page pictures, a run with progress and Stop, saving and sharing.

internal const val PDF_MIME = "application/pdf"

/** A problem already worded for the user. */
internal class ToolException(message: String) : IOException(message)

internal fun describeFileError(error: Throwable): String = when (error) {
    is ToolException -> error.message ?: "This file couldn't be processed."
    is InvalidPasswordException, is SecurityException ->
        "This file is protected with a password. Remove the password with PDF Password first."
    is FileNotFoundException -> "This file can't be opened any more. Pick it again."
    is OutOfMemoryError -> "This file is too large for the memory of this phone. Try a lower quality or fewer pages."
    else -> "This file couldn't be read. It may be damaged or in another format."
}

// ─── Files ──────────────────────────────────────────────────────────────────

private const val WORK_FOLDER = "pdf_tools"

/** Survives leaving the screen, so files are closed and deleted off the main thread. */
private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** New empty file in the cache. Files left behind by a killed app are removed after a day. */
internal fun newWorkFile(context: Context, extension: String): File {
    val folder = File(context.cacheDir, WORK_FOLDER).apply { mkdirs() }
    val old = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    folder.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
    return File(folder, "${UUID.randomUUID()}.$extension")
}

internal fun deleteLater(file: File) {
    cleanup.launch { file.delete() }
}

internal fun displayNameOf(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

/** "report.pdf" → "report". */
internal fun fileStem(name: String): String =
    name.substringBeforeLast('.', name).ifBlank { "document" }

/** Writes [file] to a place the user picked. */
internal suspend fun copyToUri(context: Context, file: File, target: Uri) = withContext(Dispatchers.IO) {
    writeToUri(context, target) { output -> file.inputStream().use { it.copyTo(output) } }
}

/** "wt" empties a longer file that is being replaced; a few providers only know "w". */
internal fun writeToUri(context: Context, target: Uri, write: (OutputStream) -> Unit) {
    val resolver = context.contentResolver
    val stream = try {
        resolver.openOutputStream(target, "wt")
    } catch (_: IllegalArgumentException) {
        resolver.openOutputStream(target)
    } catch (_: UnsupportedOperationException) {
        resolver.openOutputStream(target)
    } ?: throw FileNotFoundException()
    stream.use(write)
}

/** Creates a file in a folder picked with OpenDocumentTree. */
internal fun createInFolder(context: Context, folder: Uri, name: String, mime: String): Uri {
    val parent = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
    return DocumentsContract.createDocument(context.contentResolver, parent, mime, name)
        ?: throw ToolException("Files can't be created in this folder. Pick another one.")
}

internal fun Context.shareFile(uri: Uri, mime: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The chooser hands the read permission on only when the file is also in the clip data.
    send.clipData = android.content.ClipData.newRawUri(null, uri)
    val chooser = Intent.createChooser(send, null)
    if (this !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "No app on this device can take this file", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(this, "The app this file came from doesn't allow sharing it", Toast.LENGTH_SHORT).show()
    }
}

// ─── A picked document ──────────────────────────────────────────────────────

/** Scale that fits a page into [maxWidth] × [maxHeight] pixels. */
internal fun fitScale(width: Int, height: Int, maxWidth: Int, maxHeight: Int): Float =
    if (width <= 0 || height <= 0) 1f else min(maxWidth.toFloat() / width, maxHeight.toFloat() / height)

/**
 * A PDF copied into the cache, because the page renderer and PDFBox both need a file they can
 * seek in. [locked] documents need a password: they have no pages here.
 */
@Stable
internal class PdfDoc private constructor(
    val uri: Uri,
    val name: String,
    val file: File,
    private val descriptor: ParcelFileDescriptor?,
    private val renderer: PdfRenderer?,
) : Closeable {
    val size: Long = file.length()
    val pageCount: Int = renderer?.pageCount ?: 0
    val locked: Boolean get() = renderer == null
    val summary: String
        get() = if (locked) "${fileSizeText(size)}, password protected" else "${countOf(pageCount, "page")}, ${fileSizeText(size)}"

    // PdfRenderer allows one open page at a time and no use after close, so every call takes this lock.
    private val lock = Any()
    private var closed = false

    private fun key(index: Int, width: Int) = "${file.name}/$index/$width"

    fun cachedPage(index: Int, width: Int): Bitmap? = pictures.get(key(index, width))

    /** Page picture [width] pixels wide, on white. Null when the page is broken or the document closed. */
    fun page(index: Int, width: Int): Bitmap? {
        cachedPage(index, width)?.let { return it }
        val bitmap = try {
            render(index) { w, h -> fitScale(w, h, width, width * 3) }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } ?: return null
        pictures.put(key(index, width), bitmap)
        return bitmap
    }

    /**
     * Renders at the scale [scale] returns for the page size in points (1/72 inch). Limited to
     * 24 megapixels, which is an A3 page at 300 dpi. The caller owns the bitmap.
     */
    fun render(index: Int, scale: (width: Int, height: Int) -> Float): Bitmap? = synchronized(lock) {
        if (closed || renderer == null || index !in 0 until pageCount) return@synchronized null
        renderer.openPage(index).use { page ->
            var factor = scale(page.width, page.height)
            val pixels = page.width.toDouble() * page.height * factor * factor
            if (pixels > MAX_PIXELS) factor *= kotlin.math.sqrt(MAX_PIXELS / pixels).toFloat()
            val bitmap = Bitmap.createBitmap(
                max(1, (page.width * factor).roundToInt()),
                max(1, (page.height * factor).roundToInt()),
                Bitmap.Config.ARGB_8888,
            )
            bitmap.eraseColor(AndroidColor.WHITE)
            val matrix = Matrix().apply { setScale(factor, factor) }
            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    fun pageSize(index: Int): Pair<Int, Int> = synchronized(lock) {
        if (closed || renderer == null) return@synchronized 595 to 842
        renderer.openPage(index).use { it.width to it.height }
    }

    /** Waits for a render that is under way, so call it off the main thread. */
    override fun close() = synchronized(lock) {
        if (!closed) {
            closed = true
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
            pictures.snapshot().keys.filter { it.startsWith("${file.name}/") }.forEach { pictures.remove(it) }
            file.delete()
        }
        Unit
    }

    fun closeLater() {
        cleanup.launch { close() }
    }

    companion object {
        private const val MAX_PIXELS = 24_000_000.0

        /** Shared by all open documents, so ten files don't take ten times the memory. */
        private val pictures = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.byteCount
        }

        /** Copies and opens [uri]. With [allowLocked], a password-protected file is returned without pages. */
        suspend fun open(context: Context, uri: Uri, allowLocked: Boolean = false): PdfDoc = withContext(Dispatchers.IO) {
            val file = newWorkFile(context, "pdf")
            try {
                val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
                input.use { source ->
                    file.outputStream().use { target ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = source.read(buffer)
                            if (read < 0) break
                            target.write(buffer, 0, read)
                        }
                    }
                }
                if (file.length() == 0L) throw ToolException("This file is empty.")
                val name = displayNameOf(context, uri) ?: "document.pdf"
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = try {
                    PdfRenderer(descriptor)
                } catch (e: SecurityException) {
                    descriptor.close()
                    if (allowLocked) return@withContext PdfDoc(uri, name, file, null, null)
                    throw e
                } catch (e: Throwable) {
                    descriptor.close()
                    throw e
                }
                PdfDoc(uri, name, file, descriptor, renderer)
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
        }
    }
}

/** Opens a picked PDF with PDFBox. Large files spill to disk instead of filling the memory. */
internal fun loadWithPdfBox(context: Context, file: File, password: String = ""): PDDocument {
    PDFBoxResourceLoader.init(context.applicationContext)
    return PDDocument.load(file, password, pdfMemory())
}

internal fun pdfMemory(): MemoryUsageSetting = MemoryUsageSetting.setupMixed(16L * 1024 * 1024)

// ─── Opening one document on a screen ───────────────────────────────────────

@Stable
internal class PdfPicker(private val context: Context, private val scope: CoroutineScope, private val allowLocked: Boolean) {
    var doc by mutableStateOf<PdfDoc?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var job: Job? = null

    fun open(uri: Uri) {
        val previous = job
        job = scope.launch {
            previous?.cancelAndJoin()
            loading = true
            error = null
            try {
                val next = PdfDoc.open(context, uri, allowLocked)
                doc?.closeLater()
                doc = next
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = describeFileError(e)
            } finally {
                loading = false
            }
        }
    }

    fun release() {
        doc?.closeLater()
        doc = null
    }
}

@Composable
internal fun rememberPdfPicker(allowLocked: Boolean = false): PdfPicker {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = remember { PdfPicker(context.applicationContext, scope, allowLocked) }
    DisposableEffect(picker) { onDispose { picker.release() } }
    return picker
}

/** "Choose a PDF" before the pick, then the file with its size. Tapping it picks another one. */
@Composable
internal fun PdfPickCard(picker: PdfPicker, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) picker.open(uri)
    }
    val doc = picker.doc
    PickCard(
        icon = Icons.Filled.PictureAsPdf,
        title = doc?.name ?: "Choose a PDF",
        subtitle = when {
            picker.loading -> "Opening…"
            doc != null -> doc.summary
            else -> "The file stays on this device"
        },
        onClick = { launcher.launch(arrayOf(PDF_MIME)) },
        enabled = enabled && !picker.loading,
        modifier = modifier,
    )
    picker.error?.let { ErrorCard(it) }
}

// ─── Page pictures ──────────────────────────────────────────────────────────

private class PagePicture(val bitmap: Bitmap?, val loading: Boolean)

/** One page, rendered when it comes on screen. Fits the size given by [modifier]; [paper] fills the rest with white. */
@Composable
internal fun PdfPagePicture(
    doc: PdfDoc,
    index: Int,
    width: Int,
    modifier: Modifier = Modifier,
    description: String? = "Page ${index + 1}",
    paper: Boolean = true,
) {
    val picture by produceState(PagePicture(doc.cachedPage(index, width), true), doc, index, width) {
        value = PagePicture(doc.cachedPage(index, width), true)
        if (value.bitmap == null) {
            value = PagePicture(withContext(Dispatchers.IO) { doc.page(index, width) }, false)
        }
    }
    Box(modifier.background(if (paper) Color.White else Color.Transparent), contentAlignment = Alignment.Center) {
        val bitmap = picture.bitmap
        when {
            bitmap != null -> Image(bitmap.asImageBitmap(), description, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            picture.loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else -> Icon(Icons.Filled.BrokenImage, "This page can't be shown", tint = MaterialTheme.colorScheme.outline)
        }
    }
}

// ─── Running a tool ─────────────────────────────────────────────────────────

/** One piece of work at a time, with progress and Stop. */
@Stable
internal class PdfRun(private val scope: CoroutineScope) {
    var running by mutableStateOf(false)
        private set
    var done by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)
    var error by mutableStateOf<String?>(null)
    private var job: Job? = null

    fun start(steps: Int, block: suspend () -> Unit) {
        val previous = job
        job = scope.launch {
            previous?.cancelAndJoin()
            running = true
            error = null
            done = 0
            total = steps
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = describeFileError(e)
            } catch (e: OutOfMemoryError) {
                error = describeFileError(e)
            } finally {
                running = false
            }
        }
    }

    fun stop() {
        job?.cancel()
    }
}

@Composable
internal fun rememberPdfRun(): PdfRun {
    val scope = rememberCoroutineScope()
    return remember { PdfRun(scope) }
}

/** The primary button of a tool: runs it, then becomes Stop in the same place, with progress above. */
@Composable
internal fun PdfRunButton(
    run: PdfRun,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    unit: String = "Page",
    tone: ActionTone = ActionTone.PRIMARY,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (run.running) {
            ProgressBar(if (run.total > 0) run.done.toFloat() / run.total else 0f)
            Text(
                "$unit ${min(run.done + 1, max(run.total, 1))} of ${max(run.total, 1)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ActionButton("Stop", { run.stop() }, Modifier.fillMaxWidth(), ActionTone.DANGER, Icons.Filled.Stop)
        } else {
            ActionButton(text, onClick, Modifier.fillMaxWidth(), tone)
        }
    }
}

// ─── Finished files ─────────────────────────────────────────────────────────

/** A finished file waiting in the cache. [saved] is where the user put it. */
@Stable
internal class ToolOutput(val file: File, val name: String, val mime: String, val note: String) {
    val size: Long = file.length()
    var saved by mutableStateOf<Uri?>(null)
}

/** Holds the latest output and deletes older ones. */
@Stable
internal class OutputHolder {
    var output by mutableStateOf<ToolOutput?>(null)
        private set

    fun set(next: ToolOutput?) {
        output?.let { deleteLater(it.file) }
        output = next
    }
}

@Composable
internal fun rememberOutput(): OutputHolder {
    val holder = remember { OutputHolder() }
    DisposableEffect(holder) { onDispose { holder.set(null) } }
    return holder
}

/** Finished file: name, size, Save, and Share once it is saved. */
@Composable
internal fun OutputFileCard(output: ToolOutput, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember(output) { mutableStateOf(false) }
    var error by remember(output) { mutableStateOf<String?>(null) }
    val contract = remember(output.mime) { ActivityResultContracts.CreateDocument(output.mime) }
    val launcher = rememberLauncherForActivityResult(contract) { uri ->
        if (uri != null) scope.launch {
            saving = true
            error = null
            try {
                copyToUri(context, output.file, uri)
                output.saved = uri
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "The file couldn't be saved there. Pick another place."
            } finally {
                saving = false
            }
        }
    }
    val saved = output.saved
    SectionCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(output.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${fileSizeText(output.size)}, ${output.note}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (saved != null) {
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { context.shareFile(saved, output.mime) }) {
                    Icon(Icons.Filled.Share, "Share", Modifier.size(20.dp))
                }
            }
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (saved != null) {
            Text("Saved", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        ActionButton(
            if (saved == null) "Save" else "Save a copy",
            { launcher.launch(output.name) },
            Modifier.fillMaxWidth(),
            tone = if (saved == null) ActionTone.PRIMARY else ActionTone.SECONDARY,
            icon = Icons.Filled.Save,
            loading = saving,
        )
    }
}

/** Builds a PDF in the cache. The unfinished file is deleted when [write] fails or is cancelled. */
internal suspend fun buildFile(
    context: Context,
    extension: String,
    write: suspend (File) -> Unit,
): File = withContext(Dispatchers.IO) {
    val file = newWorkFile(context, extension)
    try {
        write(file)
        file
    } catch (e: Throwable) {
        file.delete()
        throw e
    }
}

// ─── Page ranges ────────────────────────────────────────────────────────────

/**
 * Reads "1-3, 7, 10-" for a document of [pageCount] pages into zero-based ranges, in the order
 * typed. Null when something can't be read or lies outside the document.
 */
internal fun parsePageRanges(text: String, pageCount: Int): List<IntRange>? {
    val parts = text.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    return parts.map { part ->
        val ends = part.split('-', '–').map { it.trim() }
        val first: Int
        val last: Int
        when (ends.size) {
            1 -> {
                first = ends[0].toIntOrNull() ?: return null
                last = first
            }
            2 -> {
                first = if (ends[0].isEmpty()) 1 else ends[0].toIntOrNull() ?: return null
                last = if (ends[1].isEmpty()) pageCount else ends[1].toIntOrNull() ?: return null
            }
            else -> return null
        }
        if (first < 1 || last > pageCount || first > last) return null
        first - 1 until last
    }
}

/** Zero-based page numbers as people write them: 0,1,2,4 → "1-3, 5". */
internal fun describePages(pages: Collection<Int>): String {
    val sorted = pages.distinct().sorted()
    val parts = mutableListOf<String>()
    var start = 0
    for (i in sorted.indices) {
        if (i == sorted.lastIndex || sorted[i + 1] != sorted[i] + 1) {
            parts += if (sorted[start] == sorted[i]) "${sorted[i] + 1}" else "${sorted[start] + 1}-${sorted[i] + 1}"
            start = i + 1
        }
    }
    return parts.joinToString(", ")
}
