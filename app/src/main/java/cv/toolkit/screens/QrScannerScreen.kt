package cv.toolkit.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import cv.toolkit.R
import cv.toolkit.imaging.BusyCard
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.decodeUpright
import cv.toolkit.imaging.describeImageProblem
import cv.toolkit.imaging.emailContent
import cv.toolkit.imaging.imageWork
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.shareText
import cv.toolkit.ui.theme.findActivity
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private const val HISTORY_SIZE = 50

/** Enough for small codes, and small enough to read quickly. */
private const val PHOTO_PIXELS = 12_000_000L

/** @property open what the button named [openText] starts, or null when there is nothing to open */
private class Scan(
    val text: String,
    val kind: String,
    val format: String,
    val details: List<Pair<String, String>>,
    val openText: String,
    val open: Intent?,
) {
    val time: String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}

@Composable
fun QrScannerScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val history = remember { mutableStateListOf<Scan>() }
    var shown by remember { mutableStateOf<Scan?>(null) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var readingPhoto by remember { mutableStateOf(false) }

    fun onFound(barcode: Barcode) {
        if (shown != null) return
        val scan = describeScan(barcode) ?: return
        problem = null
        shown = scan
        history.add(0, scan)
        if (history.size > HISTORY_SIZE) history.removeAt(history.lastIndex)
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            readingPhoto = true
            problem = null
            shown = null
            showHistory = false
            imageWork { readPhoto(context, uri) }
                .onSuccess { if (it != null) onFound(it) else problem = "No code found in this photo. Try a sharper or closer one." }
                .onFailure { problem = describeImageProblem(it) }
            readingPhoto = false
        }
    }
    val pickPhoto: () -> Unit = {
        try {
            photoPicker.launch("image/*")
        } catch (_: ActivityNotFoundException) {
            problem = "This phone has no app to choose pictures with."
        }
    }

    BackHandler(enabled = shown != null || showHistory) {
        if (shown != null) shown = null else showHistory = false
    }

    ImageToolPage(
        stringResource(R.string.qr_scanner_title),
        { navController.popBackStack() },
        actions = {
            IconButton(onClick = pickPhoto) { Icon(Icons.Filled.PhotoLibrary, "Scan a photo") }
            IconButton(
                onClick = {
                    showHistory = shown != null || !showHistory
                    shown = null
                },
            ) {
                if (showHistory && shown == null) {
                    Icon(Icons.Filled.PhotoCamera, "Back to the camera")
                } else {
                    Icon(Icons.Filled.History, "Earlier scans")
                }
            }
        },
    ) {
        val scan = shown
        when {
            scan != null -> ScanResultCards(scan) {
                shown = null
                showHistory = false
            }
            showHistory -> ScanHistory(history, onOpen = { shown = it }, onClear = history::clear)
            readingPhoto -> BusyCard("Reading the photo")
            else -> {
                problem?.let { ErrorCard(it) }
                CameraStep(::onFound)
            }
        }
    }
}

// ─── Camera ─────────────────────────────────────────────────────────────────

private fun Context.mayUseCamera() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

@Composable
private fun CameraStep(onFound: (Barcode) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.mayUseCamera()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        // Android stops showing the question after it was turned down twice.
        val activity = context.findActivity()
        blocked = !granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
    }
    LaunchedEffect(Unit) {
        if (!allowed && !asked) {
            asked = true
            permission.launch(Manifest.permission.CAMERA)
        }
    }
    LifecycleResumeEffect(Unit) {
        allowed = context.mayUseCamera()
        onPauseOrDispose { }
    }

    if (allowed) {
        CameraCard(onFound)
        Hint("Reads QR, Aztec, Data Matrix and PDF417 codes, and product and shipping barcodes.")
        return
    }
    AppCard(Modifier.fillMaxWidth()) {
        EmptyState(
            Icons.Filled.PhotoCamera,
            "Allow the camera to scan",
            message = "Or scan a photo with the button at the top.",
            action = {
                if (blocked) {
                    ActionButton("Open settings", onClick = { openAppSettings(context) })
                } else {
                    ActionButton("Allow camera", onClick = { permission.launch(Manifest.permission.CAMERA) })
                }
            },
        )
    }
}

private fun openAppSettings(context: Context) {
    val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    startOrTell(context, page, "Open the settings of this app and allow the camera.")
}

@Composable
private fun CameraCard(onFound: (Barcode) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val found by rememberUpdatedState(onFound)
    var camera by remember { mutableStateOf<Camera?>(null) }
    var failed by remember { mutableStateOf(false) }
    var light by remember { mutableStateOf(false) }
    val view = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(owner, view) {
        val executor = Executors.newSingleThreadExecutor()
        val reader = BarcodeScanning.getClient()
        val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
        val closest = ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(closest).build())
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        var active = true
        analysis.setAnalyzer(executor) { frame -> readFrame(frame, reader) { if (active) found(it) } }

        val opening = ProcessCameraProvider.getInstance(context)
        opening.addListener({
            if (active) {
                try {
                    val provider = opening.get()
                    val side = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    camera = provider.bindToLifecycle(owner, side, preview, analysis)
                } catch (_: Exception) {
                    failed = true
                }
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            active = false
            analysis.clearAnalyzer()
            if (camera != null) opening.get().unbind(preview, analysis)
            camera = null
            reader.close()
            executor.shutdown()
        }
    }

    LifecycleResumeEffect(Unit) {
        onPauseOrDispose {
            camera?.cameraControl?.enableTorch(false)
            light = false
        }
    }

    if (failed) {
        ErrorCard("The camera didn't start. Close other camera apps, or scan a photo instead.")
        return
    }
    AppCard(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(0.7f)
                    .border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large),
            )
            if (camera?.cameraInfo?.hasFlashUnit() == true) {
                FilledTonalIconButton(
                    onClick = {
                        light = !light
                        camera?.cameraControl?.enableTorch(light)
                    },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(48.dp),
                ) {
                    if (light) Icon(Icons.Filled.FlashOn, "Turn the light off") else Icon(Icons.Filled.FlashOff, "Turn the light on")
                }
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
private fun readFrame(frame: ImageProxy, reader: BarcodeScanner, onFound: (Barcode) -> Unit) {
    val image = frame.image
    if (image == null) {
        frame.close()
        return
    }
    reader.process(InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees))
        .addOnSuccessListener { codes -> codes.firstOrNull { it.rawValue != null }?.let(onFound) }
        .addOnCompleteListener { frame.close() }
}

private fun readPhoto(context: Context, uri: Uri): Barcode? {
    val bitmap = decodeUpright(context.contentResolver, uri, PHOTO_PIXELS).bitmap
    return BarcodeScanning.getClient().use { reader ->
        Tasks.await(reader.process(InputImage.fromBitmap(bitmap, 0))).firstOrNull { it.rawValue != null }
    }
}

// ─── Result ─────────────────────────────────────────────────────────────────

@Composable
private fun ScanResultCards(scan: Scan, onScanAgain: () -> Unit) {
    val context = LocalContext.current
    SectionCard(
        title = scan.kind,
        trailing = {
            CopyButton(scan.text)
            IconButton(onClick = { context.shareText(scan.text) }) { Icon(Icons.Filled.Share, "Share", Modifier.size(20.dp)) }
        },
    ) {
        if (scan.details.isEmpty()) {
            SelectionContainer { Text(scan.text, style = MaterialTheme.typography.bodyMedium) }
        } else {
            Column { scan.details.forEach { (label, value) -> InfoRow(label, value) } }
        }
        Hint(scan.format)
        if (scan.open == null) {
            ScanAgainButton(ActionTone.PRIMARY, onScanAgain, Modifier.fillMaxWidth())
        } else {
            ActionRow {
                ScanAgainButton(ActionTone.SECONDARY, onScanAgain, Modifier.weight(1f))
                ActionButton(
                    scan.openText,
                    onClick = { startOrTell(context, scan.open, "This phone has no app that opens this.") },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ScanAgainButton(tone: ActionTone, onClick: () -> Unit, modifier: Modifier) {
    ActionButton("Scan again", onClick, modifier, tone, Icons.Filled.QrCodeScanner)
}

private fun startOrTell(context: Context, intent: Intent, problem: String) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun ScanHistory(history: List<Scan>, onOpen: (Scan) -> Unit, onClear: () -> Unit) {
    if (history.isEmpty()) {
        AppCard(Modifier.fillMaxWidth()) {
            EmptyState(Icons.Filled.History, "No scans yet", message = "Codes you scan are listed here until you leave.")
        }
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    if (history.size > 15) SearchField(query, { query = it }, "Search scans", Modifier.fillMaxWidth())
    val matches = history.filter { query.isBlank() || it.text.contains(query.trim(), ignoreCase = true) }
    SectionTitle("Earlier scans") {
        IconButton(onClick = onClear) { Icon(Icons.Filled.DeleteSweep, "Clear the list", Modifier.size(20.dp)) }
    }
    if (matches.isEmpty()) {
        Hint("No scan contains “${query.trim()}”.", Modifier.padding(horizontal = 4.dp))
    } else {
        AppCard(Modifier.fillMaxWidth()) {
            matches.forEachIndexed { index, scan ->
                if (index > 0) RowDivider()
                ListRow(
                    scan.text,
                    onClick = { onOpen(scan) },
                    subtitle = "${scan.kind} · ${scan.format} · ${scan.time}",
                    trailing = { CopyButton(scan.text) },
                )
            }
        }
    }
}

// ─── What a code holds ──────────────────────────────────────────────────────

private fun describeScan(barcode: Barcode): Scan? {
    val text = barcode.rawValue ?: return null
    fun scan(kind: String, details: List<Pair<String, String?>> = emptyList(), openText: String = "", open: Intent? = null) =
        Scan(
            text,
            kind,
            formatName(barcode.format),
            details.mapNotNull { (label, value) -> value?.takeIf { it.isNotBlank() }?.let { label to it } },
            openText,
            open,
        )
    return when (barcode.valueType) {
        Barcode.TYPE_URL -> scan("Link", openText = "Open", open = view(webAddress(barcode.url?.url ?: text)))
        Barcode.TYPE_PHONE -> {
            val number = barcode.phone?.number ?: text.removePrefix("tel:")
            scan("Phone number", listOf("Number" to number), "Call", Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
        }
        Barcode.TYPE_EMAIL -> {
            val email = barcode.email
            val address = email?.address ?: text.removePrefix("mailto:")
            val target = emailContent(address, email?.subject.orEmpty(), email?.body.orEmpty())
            scan(
                "Email",
                listOf("To" to address, "Subject" to email?.subject, "Message" to email?.body),
                "Write email",
                Intent(Intent.ACTION_SENDTO, Uri.parse(target)),
            )
        }
        Barcode.TYPE_SMS -> {
            val number = barcode.sms?.phoneNumber.orEmpty()
            val message = barcode.sms?.message
            scan(
                "Text message",
                listOf("To" to number, "Message" to message),
                "Write message",
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", message),
            )
        }
        Barcode.TYPE_GEO -> {
            val place = barcode.geoPoint?.let { "${it.lat},${it.lng}" }
            scan(
                "Location",
                listOf("Latitude" to barcode.geoPoint?.lat?.toString(), "Longitude" to barcode.geoPoint?.lng?.toString()),
                "Show on map",
                view(if (place != null) "geo:$place?q=$place" else text),
            )
        }
        Barcode.TYPE_WIFI -> scan(
            "Wi-Fi network",
            listOf(
                "Network" to barcode.wifi?.ssid,
                "Password" to barcode.wifi?.password,
                "Security" to when (barcode.wifi?.encryptionType) {
                    Barcode.WiFi.TYPE_OPEN -> "None"
                    Barcode.WiFi.TYPE_WEP -> "WEP"
                    Barcode.WiFi.TYPE_WPA -> "WPA"
                    else -> null
                },
            ),
        )
        Barcode.TYPE_CONTACT_INFO -> {
            val contact = barcode.contactInfo
            scan(
                "Contact",
                listOf("Name" to contact?.name?.formattedName, "Company" to contact?.organization, "Job title" to contact?.title) +
                    contact?.phones.orEmpty().map { "Phone" to it.number } +
                    contact?.emails.orEmpty().map { "Email" to it.address } +
                    contact?.urls.orEmpty().map { "Website" to it },
            )
        }
        Barcode.TYPE_CALENDAR_EVENT -> {
            val event = barcode.calendarEvent
            scan(
                "Calendar event",
                listOf(
                    "Event" to event?.summary,
                    "Starts" to event?.start?.let(::momentText),
                    "Ends" to event?.end?.let(::momentText),
                    "Place" to event?.location,
                ),
            )
        }
        Barcode.TYPE_PRODUCT -> scan("Product")
        Barcode.TYPE_ISBN -> scan("Book")
        Barcode.TYPE_DRIVER_LICENSE -> scan("Driver license")
        else -> scan("Text")
    }
}

private fun view(address: String) = Intent(Intent.ACTION_VIEW, Uri.parse(address))

private fun webAddress(text: String) =
    if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) text else "https://$text"

private fun momentText(moment: Barcode.CalendarDateTime): String {
    val day = "%04d-%02d-%02d".format(Locale.ROOT, moment.year, moment.month, moment.day)
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(day) ?: return day
    val shownDay = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(date)
    return if (moment.hours < 0) shownDay else shownDay + ", %02d:%02d".format(Locale.ROOT, moment.hours, maxOf(0, moment.minutes))
}

private fun formatName(format: Int): String = when (format) {
    Barcode.FORMAT_QR_CODE -> "QR code"
    Barcode.FORMAT_AZTEC -> "Aztec"
    Barcode.FORMAT_CODABAR -> "Codabar"
    Barcode.FORMAT_CODE_39 -> "Code 39"
    Barcode.FORMAT_CODE_93 -> "Code 93"
    Barcode.FORMAT_CODE_128 -> "Code 128"
    Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"
    Barcode.FORMAT_EAN_8 -> "EAN-8"
    Barcode.FORMAT_EAN_13 -> "EAN-13"
    Barcode.FORMAT_ITF -> "ITF"
    Barcode.FORMAT_PDF417 -> "PDF417"
    Barcode.FORMAT_UPC_A -> "UPC-A"
    Barcode.FORMAT_UPC_E -> "UPC-E"
    else -> "Barcode"
}
