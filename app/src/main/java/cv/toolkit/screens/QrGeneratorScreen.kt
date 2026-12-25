package cv.toolkit.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.google.zxing.BarcodeFormat
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.contactContent
import cv.toolkit.imaging.drawCode
import cv.toolkit.imaging.emailContent
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.linkContent
import cv.toolkit.imaging.locationContent
import cv.toolkit.imaging.phoneContent
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.smsContent
import cv.toolkit.imaging.wifiContent
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import kotlin.math.roundToInt

private enum class QrField(
    val label: String,
    val example: String? = null,
    val keyboard: KeyboardType = KeyboardType.Text,
    val isLong: Boolean = false,
) {
    TEXT("Text", "Anything you like", isLong = true),
    LINK("Link", "example.com", KeyboardType.Uri),
    NETWORK("Network name", "Home Wi-Fi"),
    PASSWORD("Password", keyboard = KeyboardType.Password),
    NAME("Name", "Alex Tan"),
    PHONE("Phone number", "+60 12-345 6789", KeyboardType.Phone),
    EMAIL("Email address", "name@example.com", KeyboardType.Email),
    COMPANY("Company (optional)"),
    SUBJECT("Subject (optional)"),
    MESSAGE("Message (optional)", isLong = true),
    LATITUDE("Latitude", "3.1390"),
    LONGITUDE("Longitude", "101.6869"),
}

private enum class QrKind(val label: String, val effect: String, vararg val fields: QrField) {
    TEXT("Text", "Scanning shows the text.", QrField.TEXT),
    LINK("Link", "Scanning opens the page.", QrField.LINK),
    WIFI("Wi-Fi", "Scanning joins the network.", QrField.NETWORK, QrField.PASSWORD),
    CONTACT(
        "Contact",
        "Scanning adds the person to the contacts.",
        QrField.NAME, QrField.PHONE, QrField.EMAIL, QrField.COMPANY,
    ),
    EMAIL("Email", "Scanning starts an email.", QrField.EMAIL, QrField.SUBJECT, QrField.MESSAGE),
    PHONE("Phone", "Scanning dials the number.", QrField.PHONE),
    SMS("SMS", "Scanning starts a text message.", QrField.PHONE, QrField.MESSAGE),
    LOCATION("Location", "Scanning shows the place on a map.", QrField.LATITUDE, QrField.LONGITUDE),
}

private enum class WifiSecurity(val label: String, val code: String) {
    WPA("WPA", "WPA"),
    WEP("WEP", "WEP"),
    OPEN("None", "nopass"),
}

private data class QrOrder(val content: String, val side: Int)

private val typedSaver = listSaver<SnapshotStateMap<QrField, String>, String>(
    save = { typed -> typed.flatMap { listOf(it.key.name, it.value) } },
    restore = { saved ->
        mutableStateMapOf<QrField, String>().apply {
            saved.chunked(2).forEach { (field, text) -> put(QrField.valueOf(field), text) }
        }
    },
)

@Composable
fun QrGeneratorScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    var kind by rememberSaveable { mutableStateOf(QrKind.TEXT) }
    val typed = rememberSaveable(saver = typedSaver) { mutableStateMapOf() }
    var security by rememberSaveable { mutableStateOf(WifiSecurity.WPA) }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var side by rememberSaveable { mutableFloatStateOf(512f) }

    ImageToolPage(stringResource(R.string.qr_generator_title), { navController.popBackStack() }, exporter) {
        ChipSelector(QrKind.entries, kind, onSelect = { kind = it }) { it.label }
        SectionCard {
            Hint(kind.effect)
            val fields = kind.fields.filter { it != QrField.PASSWORD || security != WifiSecurity.OPEN }
            fields.forEach { field ->
                QrTextField(field, typed[field].orEmpty(), isLast = field == fields.last()) { typed[field] = it }
            }
            if (kind == QrKind.WIFI) {
                PillTabs(WifiSecurity.entries, security, onSelect = { security = it }) { it.label }
                SwitchRow("Hidden network", hidden, onCheckedChange = { hidden = it })
            }
        }
        val content = qrContent(kind, security, hidden) { typed[it].orEmpty() }
        val code = rememberComputed(Unit, QrOrder(content, side.roundToInt())) { order ->
            if (order.content.isBlank()) null else drawCode(order.content, BarcodeFormat.QR_CODE, order.side, order.side)
        }
        SectionCard {
            val picture = code.value
            if (picture != null) PictureBox(picture, "QR code", maxHeight = 280.dp, backdrop = Color.White)
            if (content.isBlank()) Hint(missingText(kind) { typed[it].orEmpty() })
            AppSlider(
                "Picture size",
                side,
                onValueChange = { side = it },
                valueText = "${side.roundToInt()} px",
                valueRange = 256f..1024f,
                steps = 5,
            )
        }
        code.problem?.let { ErrorCard(it) }
        val picture = code.current
        val item = remember(picture) {
            picture?.let { ExportItem("qr_code.png", PictureFormat.PNG.mimeType) { out -> it.encodeTo(out, PictureFormat.PNG) } }
        }
        SaveShareRow(exporter, item)
    }
}

@Composable
private fun QrTextField(field: QrField, value: String, isLast: Boolean, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val problem = coordinateProblem(field, value)
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val isPassword = field == QrField.PASSWORD
    AppTextField(
        value,
        onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(field.label) },
        placeholder = field.example?.let { { Text(it) } },
        trailingIcon = when {
            isPassword -> {
                {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        if (showPassword) {
                            Icon(Icons.Filled.VisibilityOff, "Hide password", Modifier.size(20.dp))
                        } else {
                            Icon(Icons.Filled.Visibility, "Show password", Modifier.size(20.dp))
                        }
                    }
                }
            }
            value.isNotEmpty() -> {
                { IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, "Clear", Modifier.size(20.dp)) } }
            }
            else -> null
        },
        supportingText = problem?.let { { Text(it) } },
        isError = problem != null,
        visualTransformation = if (isPassword && !showPassword) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = field.keyboard,
            imeAction = when {
                field.isLong -> ImeAction.Default
                isLast -> ImeAction.Done
                else -> ImeAction.Next
            },
        ),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        singleLine = !field.isLong,
        minLines = if (field.isLong) 3 else 1,
        maxLines = if (field.isLong) 6 else 1,
    )
}

private fun coordinateProblem(field: QrField, value: String): String? {
    val limit = when (field) {
        QrField.LATITUDE -> 90
        QrField.LONGITUDE -> 180
        else -> return null
    }
    if (value.isBlank() || value.trim() == "-") return null
    val degrees = value.trim().toDoubleOrNull()
    val isValid = degrees != null && degrees in -limit.toDouble()..limit.toDouble()
    return if (isValid) null else "Enter a number from -$limit to $limit"
}

/** Why there is no code yet. */
private fun missingText(kind: QrKind, text: (QrField) -> String): String {
    val needed = kind.fields.take(if (kind == QrKind.LOCATION) 2 else 1)
    val missing = needed.firstOrNull { text(it).isBlank() }
    return if (missing != null) "Fill in “${missing.label}” to get the code." else "Check the entry above to get the code."
}

/** Empty until everything the code needs is filled in. */
private fun qrContent(kind: QrKind, security: WifiSecurity, hidden: Boolean, text: (QrField) -> String): String = when (kind) {
    QrKind.TEXT -> text(QrField.TEXT)
    QrKind.LINK -> linkContent(text(QrField.LINK))
    QrKind.WIFI -> wifiContent(text(QrField.NETWORK), text(QrField.PASSWORD), security.code, hidden)
    QrKind.CONTACT ->
        contactContent(text(QrField.NAME), text(QrField.PHONE), text(QrField.EMAIL), text(QrField.COMPANY))
    QrKind.EMAIL -> emailContent(text(QrField.EMAIL), text(QrField.SUBJECT), text(QrField.MESSAGE))
    QrKind.PHONE -> phoneContent(text(QrField.PHONE))
    QrKind.SMS -> smsContent(text(QrField.PHONE), text(QrField.MESSAGE))
    QrKind.LOCATION -> locationContent(text(QrField.LATITUDE), text(QrField.LONGITUDE))
}
