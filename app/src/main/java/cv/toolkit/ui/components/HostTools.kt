package cv.toolkit.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import cv.toolkit.data.LocalNetworkAccess
import cv.toolkit.navigation.Screen
import cv.toolkit.navigation.Tool
import cv.toolkit.navigation.ToolRegistry

/** Hosts the user has tested, newest first. Shared by all network tools and kept on the device. */
class HostHistory private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("host_history", Context.MODE_PRIVATE)

    var hosts by mutableStateOf(prefs.getString(KEY, null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList())
        private set

    fun add(host: String) {
        val entry = host.trim()
        if (entry.isEmpty() || '\n' in entry) return
        hosts = (listOf(entry) + hosts.filterNot { it.equals(entry, ignoreCase = true) }).take(MAX)
        prefs.edit { putString(KEY, hosts.joinToString("\n")) }
    }

    companion object {
        private const val KEY = "hosts"
        private const val MAX = 8

        @Volatile private var instance: HostHistory? = null

        fun get(context: Context): HostHistory = instance ?: synchronized(this) {
            instance ?: HostHistory(context.applicationContext).also { instance = it }
        }
    }
}

/** Opens another tool with a host already filled in. Provided by the app root. */
val LocalHostToolLauncher = staticCompositionLocalOf<(Screen, String) -> Unit> { { _, _ -> } }

/** Carries the host from the tool that was left to the one being opened. */
object HostHandoff {
    private var pending: String? = null

    fun send(host: String) { pending = host }

    fun take(): String? = pending.also { pending = null }
}

/** A tool's host input. [startNow] is true when another tool sent the host, so the run can start by itself. */
class HostInput(private val state: MutableState<String>, val startNow: Boolean) {
    var text: String by state
}

@Composable
fun rememberHostInput(default: String = ""): HostInput {
    val sent = remember { HostHandoff.take() }
    val state = rememberSaveable { mutableStateOf(sent ?: default) }
    return remember { HostInput(state, startNow = sent != null) }
}

/** Host or address field with a clear button, and recent hosts (or [suggestions] at first) one tap away. */
@Composable
fun HostField(
    value: String,
    onValueChange: (String) -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Host or IP address",
    placeholder: String = "example.com",
    suggestions: List<String> = listOf("1.1.1.1", "8.8.8.8", "google.com"),
    enabled: Boolean = true,
    error: String? = null,
) {
    val context = LocalContext.current
    val recent = HostHistory.get(context).hosts
    val focus = LocalFocusManager.current
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        AppTextField(
            value = value,
            onValueChange = { text -> onValueChange(text.filterNot(Char::isWhitespace)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            trailingIcon = if (!enabled) null else {
                {
                    if (value.isEmpty()) {
                        IconButton(onClick = { context.clipboardHost()?.let(onValueChange) }) {
                            Icon(Icons.Filled.ContentPaste, "Paste", Modifier.size(20.dp))
                        }
                    } else {
                        IconButton(onClick = { onValueChange("") }) { Icon(Icons.Filled.Close, "Clear", Modifier.size(20.dp)) }
                    }
                }
            },
            supportingText = error?.let { { Text(it) } },
            isError = error != null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = {
                focus.clearFocus()
                onGo()
            }),
        )
        val shown = (recent + suggestions).distinctBy { it.lowercase() }.filterNot { it.equals(value, ignoreCase = true) }.take(8)
        if (enabled && shown.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it }) { host ->
                    AppFilterChip(
                        selected = false,
                        onClick = { onValueChange(host) },
                        label = { Text(host, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

/** The tools that make sense for [host]: a LAN device has no WHOIS record, an address has no certificate. */
fun toolsForHost(host: String): List<Tool> {
    val isAddress = ':' in host || host.split('.').let { parts -> parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 } }
    val screens = buildList {
        add(Screen.PingTest)
        add(Screen.ContinuousPing)
        add(Screen.Traceroute)
        add(Screen.PortScan)
        if (!LocalNetworkAccess.isLocalTarget(host)) {
            add(Screen.IpLookup)
            add(Screen.WhoisLookup)
            if (!isAddress) {
                add(Screen.DnsLookup)
                add(Screen.SSLChecker)
                add(Screen.HttpHeaders)
            }
        }
    }
    return screens.mapNotNull { ToolRegistry.find(it.route) }
}

/** What to do next with a host found in a result: copy it, or run another tool on it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostActionsSheet(host: String, onDismiss: () -> Unit, name: String? = null, current: Screen? = null) {
    val launch = LocalHostToolLauncher.current
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 10.dp)) {
            Text(
                name ?: host,
                Modifier.padding(horizontal = 14.dp),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (name != null && name != host) {
                Text(
                    host,
                    Modifier.padding(horizontal = 14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ListRow(
                title = "Copy address",
                onClick = {
                    context.copyText(host)
                    onDismiss()
                },
                modifier = Modifier.padding(top = 8.dp),
                leading = { TintedIcon(Icons.Filled.ContentCopy, MaterialTheme.colorScheme.onSurfaceVariant) },
            )
            toolsForHost(host).filter { it.screen != current }.forEach { tool ->
                ListRow(
                    title = stringResource(tool.title),
                    onClick = {
                        onDismiss()
                        launch(tool.screen, host)
                    },
                    leading = { TintedIcon(tool.icon, MaterialTheme.colorScheme.primary) },
                )
            }
        }
    }
}

/** The first line of the clipboard without spaces, short enough to be a host name. */
private fun Context.clipboardHost(): String? {
    val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClip
    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text ?: return null
    return text.trim().lineSequence().first().filterNot(Char::isWhitespace).take(253).ifEmpty { null }
}
