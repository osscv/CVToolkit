package cv.toolkit.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.TransactionTooLargeException
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.NumberText

/** Copies [text]. Android 13 and newer show their own confirmation, so only older ones get a toast. */
fun Context.copyText(text: String, label: String = "CV Toolkit") {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    tooLongIsNoCrash {
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }
}

fun Context.shareText(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    tooLongIsNoCrash { startActivity(Intent.createChooser(send, null)) }
}

/** Android hands text to other apps in a parcel of about 1 MB and throws when it doesn't fit. */
private inline fun Context.tooLongIsNoCrash(send: () -> Unit) {
    try {
        send()
    } catch (e: RuntimeException) {
        val tooLong = generateSequence<Throwable>(e) { it.cause }.any { it is TransactionTooLargeException }
        Toast.makeText(this, if (tooLong) "This text is too long to copy or share" else "That didn't work. Try again.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun CopyButton(text: String, modifier: Modifier = Modifier, description: String = "Copy") {
    val context = LocalContext.current
    IconButton(onClick = { context.copyText(text) }, modifier = modifier, enabled = text.isNotEmpty()) {
        Icon(Icons.Filled.ContentCopy, description, Modifier.size(20.dp))
    }
}

/** Slider with its name on the left and current value on the right. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueText: String,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(valueText, style = NumberText.Small, color = MaterialTheme.colorScheme.primary)
        }
        // The value is written above, so a dot for every step would only add noise.
        val colors = SliderDefaults.colors(
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
            disabledActiveTickColor = Color.Transparent,
            disabledInactiveTickColor = Color.Transparent,
        )
        // From minus to plus: fill from zero in the middle, so "unchanged" looks unchanged.
        val centered = valueRange.start < 0f && valueRange.start == -valueRange.endInclusive
        val state = remember(valueRange, steps) { SliderState(value, steps, valueRange) }
        state.value = value
        Slider(
            state = state,
            onValueChange = onValueChange,
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = valueText
            },
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
            colors = colors,
            track = {
                if (centered) SliderDefaults.CenteredTrack(it, enabled = enabled, colors = colors)
                else SliderDefaults.Track(it, enabled = enabled, colors = colors)
            },
        )
    }
}

/** Setting with a switch; the whole row toggles. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = onCheckedChange).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Card that opens a file or photo picker. After a pick, pass the file name as [title]. */
@Composable
fun PickCard(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    AppCard(onClick = onClick, modifier = modifier.fillMaxWidth(), enabled = enabled) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            TintedIcon(icon, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** Text a tool produced: titled card, selectable, with copy and share. */
@Composable
fun OutputCard(
    text: String,
    modifier: Modifier = Modifier,
    title: String = "Result",
    mono: Boolean = true,
    maxHeight: Dp = 360.dp,
    actions: @Composable RowScope.() -> Unit = {},
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val context = LocalContext.current
    AppCard(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            actions()
            CopyButton(text)
            IconButton(onClick = { context.shareText(text) }, enabled = text.isNotEmpty()) {
                Icon(Icons.Filled.Share, "Share", Modifier.size(20.dp))
            }
        }
        SelectionContainer(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            Text(
                text,
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                style = if (mono) MonoText.Body else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (footer != null) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = footer)
    }
}
