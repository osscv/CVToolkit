package cv.toolkit.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.ToolScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun PdfViewerScreen(navController: NavController) {
    val context = LocalContext.current
    val picker = rememberPdfPicker()
    val doc = picker.doc
    var showInfo by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) picker.open(uri)
    }
    val choose = { launcher.launch(arrayOf(PDF_MIME)) }

    key(doc) {
        val pager = rememberPagerState { doc?.pageCount ?: 0 }
        ToolScaffold(
            title = doc?.name ?: stringResource(R.string.pdf_viewer_title),
            onBack = { navController.popBackStack() },
            actions = {
                if (doc != null) {
                    IconButton(onClick = { showInfo = true }) { Icon(Icons.Filled.Info, "File details") }
                    IconButton(onClick = { context.shareFile(doc.uri, PDF_MIME) }) { Icon(Icons.Filled.Share, "Share") }
                    IconButton(onClick = choose) { Icon(Icons.Filled.FolderOpen, "Open another file") }
                }
            },
            bottomBar = { if (doc != null && doc.pageCount > 1) PageBar(doc, pager) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                picker.error?.let { ErrorCard(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                when {
                    picker.loading -> LoadingState(message = "Opening…")
                    doc == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            Icons.Filled.PictureAsPdf,
                            "No file open",
                            message = "Files are read on this device only.",
                            action = { ActionButton("Choose a PDF", choose) },
                        )
                    }
                    else -> Pages(doc, pager)
                }
            }
        }
    }

    if (showInfo && doc != null) DetailsDialog(doc) { showInfo = false }
}

@Composable
private fun Pages(doc: PdfDoc, pager: PagerState) {
    val zoom = remember { PageZoom() }
    LaunchedEffect(pager.currentPage) { zoom.reset() }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val width = constraints.maxWidth.coerceIn(1, 2160)
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 16.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            userScrollEnabled = !zoom.zoomed,
        ) { index ->
            val current = index == pager.currentPage
            // Zoomed pages are drawn again with more detail on top of the first picture.
            val sharp by produceState<android.graphics.Bitmap?>(null, doc, index, current && zoom.needsDetail) {
                value = if (current && zoom.needsDetail) withContext(Dispatchers.IO) { doc.page(index, width * 2) } else null
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .zoomGestures(zoom)
                    .graphicsLayer {
                        if (current) {
                            scaleX = zoom.scale
                            scaleY = zoom.scale
                            translationX = zoom.offset.x
                            translationY = zoom.offset.y
                        }
                    },
            ) {
                PdfPagePicture(doc, index, width, Modifier.fillMaxSize(), paper = false)
                sharp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            }
        }
        if (zoom.zoomed) {
            Surface(
                onClick = { zoom.reset() },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.ZoomOutMap, null, Modifier.size(18.dp))
                    Text("Reset zoom, ${(zoom.scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun PageBar(doc: PdfDoc, pager: PagerState) {
    val scope = rememberCoroutineScope()
    val strip = rememberLazyListState()
    var jumping by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) { strip.animateScrollToItem((pager.currentPage - 2).coerceAtLeast(0)) }

    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.navigationBarsPadding().padding(top = 12.dp)) {
            LazyRow(
                state = strip,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(doc.pageCount) { index ->
                    val shape = MaterialTheme.shapes.extraSmall
                    PdfPagePicture(
                        doc,
                        index,
                        160,
                        Modifier
                            .size(width = 48.dp, height = 66.dp)
                            .clip(shape)
                            .border(
                                if (index == pager.currentPage) 2.dp else 1.dp,
                                if (index == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape,
                            )
                            .clickable(onClickLabel = "Go to page ${index + 1}") { scope.launch { pager.scrollToPage(index) } },
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                    enabled = pager.currentPage > 0,
                ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous page") }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    TextButton(onClick = { jumping = true }) { Text("Page ${pager.currentPage + 1} of ${doc.pageCount}") }
                }
                IconButton(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    enabled = pager.currentPage < doc.pageCount - 1,
                ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next page") }
            }
        }
    }

    if (jumping) {
        JumpDialog(doc.pageCount, onDismiss = { jumping = false }) { page ->
            jumping = false
            scope.launch { pager.scrollToPage(page) }
        }
    }
}

@Composable
private fun JumpDialog(pageCount: Int, onDismiss: () -> Unit, onJump: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    fun go() {
        val page = text.toIntOrNull()
        if (page != null && page in 1..pageCount) {
            onJump(page - 1)
        } else {
            failed = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to page") },
        text = {
            AppTextField(
                value = text,
                onValueChange = { value ->
                    text = value.filter { it.isDigit() }.take(6)
                    failed = false
                },
                label = { Text("Page number") },
                supportingText = { Text("1 to $pageCount") },
                isError = failed,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { go() }),
            )
        },
        confirmButton = { TextButton(onClick = { go() }) { Text("Go") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun DetailsDialog(doc: PdfDoc, onDismiss: () -> Unit) {
    val paper by produceState("–", doc) {
        val (width, height) = withContext(Dispatchers.IO) { doc.pageSize(0) }
        value = "${pointsToMillimetres(width)} × ${pointsToMillimetres(height)} mm"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("File details") },
        text = {
            Column {
                InfoRow("Name", doc.name)
                InfoRow("Pages", "${doc.pageCount}")
                InfoRow("Size", fileSizeText(doc.size))
                InfoRow("First page", paper)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

internal fun pointsToMillimetres(points: Int): Int = (points * 25.4 / 72).roundToInt()

// ─── Zoom ───────────────────────────────────────────────────────────────────

@Stable
private class PageZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    val zoomed by derivedStateOf { scale > 1.01f }
    val needsDetail by derivedStateOf { scale > 1.6f }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    /** Zooms around [centroid] so the point under the fingers stays there, and keeps the page on screen. */
    fun transform(centroid: Offset, zoom: Float, pan: Offset, size: IntSize) {
        val next = (scale * zoom).coerceIn(1f, 5f)
        val factor = next / scale
        val fromCenter = centroid - Offset(size.width / 2f, size.height / 2f)
        val moved = (offset - fromCenter) * factor + fromCenter + pan
        val limitX = size.width * (next - 1f) / 2f
        val limitY = size.height * (next - 1f) / 2f
        scale = next
        offset = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
    }
}

/** Pinch and double tap to zoom, drag while zoomed. A plain swipe is left to the pager. */
private fun Modifier.zoomGestures(zoom: PageZoom): Modifier = this
    .pointerInput(zoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val event = awaitPointerEvent()
                if (event.changes.count { it.pressed } > 1 || zoom.zoomed) {
                    val centroid = event.calculateCentroid(useCurrent = false)
                    val change = event.calculateZoom()
                    val pan = event.calculatePan()
                    if (centroid.isSpecified && (change != 1f || pan != Offset.Zero)) {
                        zoom.transform(centroid, change, pan, size)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    .pointerInput(zoom) {
        detectTapGestures(onDoubleTap = { position ->
            if (zoom.zoomed) zoom.reset() else zoom.transform(position, 2.5f, Offset.Zero, size)
        })
    }
