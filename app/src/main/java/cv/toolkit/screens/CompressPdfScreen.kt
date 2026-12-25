package cv.toolkit.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import cv.toolkit.R
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PdfPreset(val label: String, val quality: Int?) {
    LOW("Smallest", 50),
    MEDIUM("Balanced", 70),
    HIGH("Best quality", 85),
    CUSTOM("Custom", null),
}

private val pdfDpiChoices = listOf(72, 100, 150, 200)

private data class PdfCompression(val quality: Int, val dpi: Int, val gray: Boolean)

private class SamplePage(val bitmap: Bitmap, val bytes: Int)

@Composable
fun CompressPdfScreen(navController: NavController) {
    val context = LocalContext.current
    val picker = rememberPdfPicker()
    val doc = picker.doc
    val run = rememberPdfRun()
    val result = rememberOutput()
    var preset by rememberSaveable { mutableStateOf(PdfPreset.MEDIUM) }
    var customQuality by rememberSaveable { mutableIntStateOf(60) }
    var dpi by rememberSaveable { mutableIntStateOf(150) }
    var gray by rememberSaveable { mutableStateOf(false) }
    val settings = PdfCompression(preset.quality ?: customQuality, dpi, gray)

    LaunchedEffect(doc, settings) {
        result.set(null)
        run.error = null
    }
    // The estimate comes from really compressing the first page, not from a formula.
    val sample by produceState<SamplePage?>(null, doc, settings) {
        value = null
        if (doc != null) {
            delay(200)
            value = withContext(Dispatchers.IO) { samplePage(doc, settings) }
        }
    }

    ToolPage(stringResource(R.string.compress_pdf_title), { navController.popBackStack() }) {
        PdfPickCard(picker, enabled = !run.running)
        if (doc != null) {
            SectionCard {
                Labelled("Quality") {
                    ChipSelector(PdfPreset.entries, preset, { preset = it }, enabled = !run.running) { it.label }
                }
                if (preset == PdfPreset.CUSTOM) {
                    AppSlider(
                        "Picture quality",
                        customQuality.toFloat(),
                        { customQuality = it.roundToInt() },
                        "$customQuality%",
                        valueRange = 10f..100f,
                        enabled = !run.running,
                    )
                }
                Labelled("Resolution") {
                    ChipSelector(pdfDpiChoices, dpi, { dpi = it }, enabled = !run.running) { "$it dpi" }
                }
                SwitchRow("Black and white", gray, { gray = it }, enabled = !run.running)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Metric("Size now", fileSizeText(doc.size), Modifier.weight(1f))
                    Metric(
                        "Size after, about",
                        sample?.let { fileSizeText(it.bytes.toLong() * doc.pageCount) } ?: "–",
                        Modifier.weight(1f),
                    )
                }
                HintText("Pages become pictures, so text can't be selected or searched afterwards.")
                PdfRunButton(
                    run,
                    "Compress",
                    onClick = {
                        run.start(doc.pageCount) {
                            val file = buildFile(context, "pdf") { file -> compressPdf(context, doc, settings, file) { run.done = it } }
                            result.set(
                                ToolOutput(file, "${fileStem(doc.name)}_compressed.pdf", PDF_MIME, sizeChange(doc.size, file.length())),
                            )
                        }
                    },
                    tone = if (result.output == null) ActionTone.PRIMARY else ActionTone.SECONDARY,
                )
            }
        }
        run.error?.let { ErrorCard(it) }
        result.output?.let {
            if (doc != null && it.size >= doc.size) {
                ErrorCard("The result isn't smaller than the original. Try a lower quality or resolution, or keep the original.")
            }
            OutputFileCard(it)
        }
        if (doc != null) sample?.let { FirstPage(it) }
    }
}

@Composable
private fun FirstPage(sample: SamplePage) {
    SectionCard(title = "First page after compressing") {
        Box(Modifier.fillMaxWidth().heightIn(max = 420.dp), contentAlignment = Alignment.Center) {
            Image(
                sample.bitmap.asImageBitmap(),
                "First page after compressing",
                Modifier
                    .aspectRatio(sample.bitmap.width.toFloat() / sample.bitmap.height)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(Color.White)
                    .fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/** "42% smaller", "5% larger" or "same size". */
internal fun sizeChange(before: Long, after: Long): String {
    if (before <= 0) return "new file"
    val percent = ((after - before) * 100.0 / before).roundToInt()
    return when {
        percent < 0 -> "${abs(percent)}% smaller"
        percent > 0 -> "$percent% larger"
        else -> "same size"
    }
}

// ─── Compressing ────────────────────────────────────────────────────────────

private fun pageJpeg(doc: PdfDoc, index: Int, settings: PdfCompression): ByteArray {
    var page = doc.render(index) { _, _ -> settings.dpi / 72f }
        ?: throw ToolException("Page ${index + 1} can't be read, so the file wasn't compressed.")
    try {
        if (settings.gray) {
            val gray = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
            Canvas(gray).drawBitmap(page, 0f, 0f, paint)
            page.recycle()
            page = gray
        }
        return jpegBytes(page, settings.quality)
    } finally {
        page.recycle()
    }
}

private fun samplePage(doc: PdfDoc, settings: PdfCompression): SamplePage? = try {
    val bytes = pageJpeg(doc, 0, settings)
    val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.let { SamplePage(it, bytes.size) }
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

private suspend fun compressPdf(context: Context, doc: PdfDoc, settings: PdfCompression, target: File, onPage: (Int) -> Unit) {
    PDFBoxResourceLoader.init(context.applicationContext)
    PDDocument(pdfMemory()).use { document ->
        repeat(doc.pageCount) { index ->
            currentCoroutineContext().ensureActive()
            onPage(index)
            val (width, height) = doc.pageSize(index)
            val page = PDPage(PDRectangle(width.toFloat(), height.toFloat()))
            document.addPage(page)
            val picture = JPEGFactory.createFromByteArray(document, pageJpeg(doc, index, settings))
            PDPageContentStream(document, page).use { it.drawImage(picture, 0f, 0f, width.toFloat(), height.toFloat()) }
        }
        currentCoroutineContext().ensureActive()
        document.save(target)
    }
}
