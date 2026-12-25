package cv.toolkit.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.SubcomposeAsyncImage
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.data.IpHistoryEntry
import cv.toolkit.data.IpHistoryManager
import cv.toolkit.data.IpInfo
import cv.toolkit.data.OpenData
import cv.toolkit.navigation.Screen
import cv.toolkit.network.IpLookup
import cv.toolkit.network.IpLookupException
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.ErrorState
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.MapPreview
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.TintedIcon
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.rememberHostInput
import cv.toolkit.ui.components.shareText
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.extendedColors
import cv.toolkit.ui.theme.findActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HISTORY_PREVIEW = 3

private enum class IpSection(val label: String) {
    LOCATION("Location"),
    NETWORK("Network"),
    SECURITY("Security"),
    TIME("Time zone"),
    COUNTRY("Country"),
}

/** What was found, and the name it was found under when the user typed a domain. */
private class LookupResult(val addresses: List<IpInfo>, val host: String? = null)

@Composable
fun IpLookupScreen(navController: NavController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val history = remember { IpHistoryManager(context.applicationContext) }
    DisposableEffect(history) { onDispose { history.close() } }

    val input = rememberHostInput()
    var fieldError by remember { mutableStateOf<String?>(null) }
    // Null means "my own addresses".
    var target by rememberSaveable { mutableStateOf(input.text.takeIf { input.startNow }) }
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<LookupResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var entries by remember { mutableStateOf<List<IpHistoryEntry>>(emptyList()) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var section by rememberSaveable { mutableStateOf(IpSection.LOCATION) }
    var showAllHistory by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<String?>(null) }
    // Set when a past lookup is opened, so it is shown as it was instead of being fetched again.
    var fromHistory by remember { mutableStateOf<IpInfo?>(null) }

    LaunchedEffect(target, attempt) {
        val wanted = target
        fromHistory?.let { saved ->
            fromHistory = null
            result = LookupResult(listOf(saved))
            error = null
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            val found = if (wanted == null) lookUpOwn() else lookUp(wanted)
            result = found
            selected = 0
            withContext(Dispatchers.IO) { found.addresses.asReversed().forEach(history::addEntry) }
            if (wanted != null) context.findActivity()?.let { activity ->
                AdMobManager.trackIpLookupUsage(activity)
                AdMobManager.trackIpLookupForReward(
                    activity,
                    onShowReward = { AdMobManager.showRewardedAd(activity, onRewarded = {}) },
                    onSkip = {},
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            result = null
            error = if (e is IpLookupException) e.message else OpenData.describe(e)
        } finally {
            loading = false
        }
        entries = withContext(Dispatchers.IO) { history.getHistory() }
    }
    LaunchedEffect(Unit) { entries = withContext(Dispatchers.IO) { history.getHistory() } }

    val submit: () -> Unit = {
        val text = input.text.trim()
        if (text.isEmpty()) {
            fieldError = "Enter an IP address or a domain name"
        } else {
            focus.clearFocus()
            HostHistory.get(context).add(text)
            result = null
            target = text
            attempt++
        }
    }
    val showOwn: () -> Unit = {
        input.text = ""
        fieldError = null
        result = null
        target = null
        attempt++
    }

    val shown = result?.addresses?.let { it.getOrNull(selected) ?: it.firstOrNull() }
    val listState = rememberLazyListState()

    ToolScaffold(
        title = stringResource(R.string.ip_lookup_title),
        onBack = { navController.popBackStack() },
        actions = {
            IconButton(onClick = { attempt++ }, enabled = !loading) { Icon(Icons.Filled.Refresh, "Refresh") }
            IconButton(onClick = { shown?.let { context.shareText(describeIp(it)) } }, enabled = shown != null) {
                Icon(Icons.Filled.Share, "Share")
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "search") {
                SectionCard {
                    HostField(
                        value = input.text,
                        onValueChange = {
                            input.text = it
                            fieldError = null
                        },
                        onGo = submit,
                        label = "IP address or domain",
                        placeholder = "8.8.8.8",
                        suggestions = listOf("8.8.8.8", "1.1.1.1", "2001:4860:4860::8888"),
                        error = fieldError,
                    )
                    ActionRow {
                        if (target != null) {
                            ActionButton("My IP", showOwn, Modifier.weight(1f), ActionTone.SECONDARY, Icons.Filled.MyLocation)
                        }
                        ActionButton(stringResource(R.string.lookup), submit, Modifier.weight(1f), loading = loading && target != null)
                    }
                }
            }

            val failure = error
            if (failure != null) {
                item(key = "error") { AppCard(Modifier.fillMaxWidth()) { ErrorState(failure, onRetry = { attempt++ }) } }
            } else if (shown == null) {
                if (loading) item(key = "loading") { LoadingState(Modifier.height(220.dp), "Looking up…") }
            } else {
                val addresses = result?.addresses.orEmpty()
                if (addresses.size > 1) {
                    item(key = "family") {
                        PillTabs(
                            options = addresses.indices.toList(),
                            selected = addresses.indexOf(shown),
                            onSelect = { selected = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { addresses[it].type ?: "Address ${it + 1}" },
                        )
                    }
                }
                item(key = "summary") {
                    SummaryCard(
                        info = shown,
                        caption = when {
                            target == null -> "Your public IP address"
                            result?.host != null -> "Address of ${result?.host}"
                            else -> "IP address"
                        },
                        onMore = { shown.ip?.let { actionsFor = it } },
                    )
                }
                item(key = "sections") {
                    ChipSelector(
                        options = IpSection.entries,
                        selected = section,
                        onSelect = { section = it },
                        label = { it.label },
                    )
                }
                item(key = "details") { DetailsCard(shown, section) }
            }

            historySection(
                entries = entries,
                expanded = showAllHistory,
                onExpand = { showAllHistory = true },
                onClear = { confirmClear = true },
                onOpen = { entry ->
                    input.text = entry.ipInfo.ip.orEmpty()
                    fieldError = null
                    fromHistory = entry.ipInfo
                    target = entry.ipInfo.ip
                    attempt++
                    scope.launch { listState.animateScrollToItem(0) }
                },
            )
            item(key = "credit") { Credit() }
        }
    }

    actionsFor?.let { HostActionsSheet(it, onDismiss = { actionsFor = null }, current = Screen.IpLookup) }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear lookup history?") },
            text = { Text("All ${entries.size} saved lookups will be deleted from this phone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        entries = emptyList()
                        scope.launch(Dispatchers.IO) { history.clear() }
                    },
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

private suspend fun lookUpOwn(): LookupResult = coroutineScope {
    val addresses = IpLookup.myAddresses()
    if (addresses.isEmpty()) throw IpLookupException("Can't find your public address. Check your internet connection and try again.")
    LookupResult(addresses.map { async { IpLookup.find(it) } }.awaitAll())
}

private suspend fun lookUp(input: String): LookupResult {
    val ip = IpLookup.resolve(input)
    return LookupResult(listOf(IpLookup.find(ip)), host = input.takeIf { it != ip })
}

/** The answer at a glance: who and where, the address itself, and a map. */
@Composable
private fun SummaryCard(info: IpInfo, caption: String, onMore: () -> Unit) {
    val context = LocalContext.current
    val colors = extendedColors
    val latitude = info.location?.latitude
    val longitude = info.location?.longitude
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer {
                        // IPv6 addresses are long, so they get a smaller size instead of three lines.
                        val long = (info.ip?.length ?: 0) > 15
                        Text(
                            info.ip ?: "–",
                            style = if (long) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
                        )
                    }
                }
                CopyButton(info.ip.orEmpty(), description = "Copy address")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompanyLogo(info.company?.logo)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        info.connection?.organization ?: info.company?.name ?: "Unknown network",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        listOfNotNull(info.location?.country?.flag?.emoji, placeName(info)).joinToString("  ").ifEmpty { "Unknown location" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                info.type?.let { StatusBadge(it, colors.info, showDot = false) }
                listOfNotNull(info.connection?.type, info.company?.type).firstOrNull { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
                    ?.let { StatusBadge(networkType(it), colors.info, showDot = false) }
                val found = securitySignals(info).filter { it.detected == true && !it.neutral }
                when {
                    found.isNotEmpty() -> found.take(3).forEach { StatusBadge(it.label, colors.danger) }
                    securitySignals(info).any { it.detected == false } -> StatusBadge("No threats found", colors.success)
                }
            }
        }
        if (latitude != null && longitude != null) {
            MapPreview(latitude, longitude, zoom = if (info.location.city != null) 9 else 4)
        }
        ActionRow(Modifier.padding(16.dp)) {
            if (latitude != null && longitude != null) {
                ActionButton("Open map", { context.openMap(latitude, longitude, info.ip) }, Modifier.weight(1f), ActionTone.SECONDARY)
            }
            ActionButton("Run a test", onMore, Modifier.weight(1f), ActionTone.SECONDARY)
        }
    }
}

@Composable
private fun CompanyLogo(url: String?) {
    val fallback = @Composable { TintedIcon(Icons.Filled.Business, MaterialTheme.colorScheme.primary) }
    if (url == null) {
        fallback()
    } else {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = null,
            modifier = Modifier.size(42.dp).clip(MaterialTheme.shapes.small).background(Color.White).padding(6.dp),
            contentScale = ContentScale.Fit,
            loading = { CircularProgressIndicator(Modifier.padding(6.dp), strokeWidth = 2.dp) },
            error = { Icon(Icons.Filled.Business, null, tint = Color.DarkGray) },
        )
    }
}

@Composable
private fun DetailsCard(info: IpInfo, section: IpSection) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    if (section == IpSection.TIME) {
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
    }
    if (section == IpSection.SECURITY) {
        SecurityCard(info)
        return
    }
    val rows = when (section) {
        IpSection.LOCATION -> locationRows(info)
        IpSection.NETWORK -> networkRows(info)
        IpSection.TIME -> timeRows(info, now)
        else -> countryRows(info)
    }
    SectionCard {
        if (rows.isEmpty()) {
            Text("No ${section.label.lowercase()} details for this address.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Column {
                rows.forEachIndexed { index, (label, value) ->
                    InfoRow(label, value)
                    if (index < rows.lastIndex) RowDivider()
                }
            }
        }
        if (section == IpSection.LOCATION && rows.isNotEmpty()) {
            Text(
                "Approximate: an IP address never shows a street address.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SecurityCard(info: IpInfo) {
    val colors = extendedColors
    val signals = securitySignals(info)
    val checked = signals.count { it.detected != null }
    val found = signals.count { it.detected == true }
    SectionCard(
        title = when {
            checked == 0 -> "Not checked"
            found == 0 -> "Nothing found"
            else -> "$found of $checked signals found"
        },
    ) {
        Column {
            signals.forEachIndexed { index, signal ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(signal.label, style = MaterialTheme.typography.titleSmall)
                        Text(signal.meaning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    when (signal.detected) {
                        true -> StatusBadge(if (signal.neutral) "Yes" else "Detected", if (signal.neutral) colors.info else colors.danger)
                        false -> StatusBadge("No", colors.success)
                        null -> StatusBadge("Not checked", MaterialTheme.colorScheme.outline)
                    }
                }
                if (index < signals.lastIndex) RowDivider()
            }
        }
    }
}

private fun LazyListScope.historySection(
    entries: List<IpHistoryEntry>,
    expanded: Boolean,
    onExpand: () -> Unit,
    onClear: () -> Unit,
    onOpen: (IpHistoryEntry) -> Unit,
) {
    if (entries.isEmpty()) return
    item(key = "history") {
        AppCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent lookups", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onClear) { Text("Clear") }
            }
            val visible = if (expanded) entries else entries.take(HISTORY_PREVIEW)
            visible.forEach { entry ->
                ListRow(
                    title = entry.ipInfo.ip.orEmpty(),
                    subtitle = listOfNotNull(entry.ipInfo.location?.country?.flag?.emoji, placeName(entry.ipInfo)).joinToString("  "),
                    onClick = { onOpen(entry) },
                    trailing = {
                        Text(
                            DateUtils.getRelativeTimeSpanString(
                                entry.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE,
                            ).toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }
            if (!expanded && entries.size > HISTORY_PREVIEW) {
                TextButton(onClick = onExpand, Modifier.padding(start = 4.dp, bottom = 4.dp)) { Text("Show all ${entries.size}") }
            } else {
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun Credit() {
    val uriHandler = LocalUriHandler.current
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        TextButton(onClick = { runCatching { uriHandler.openUri("https://data.dkly.net") } }) {
            Text("IP Address Lookup API and Data is provided by dklyDataHUB", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun Context.openMap(latitude: Double, longitude: Double, label: String?) {
    val point = "$latitude,$longitude"
    val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$point?q=$point(${Uri.encode(label ?: "IP address")})"))
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/?mlat=$latitude&mlon=$longitude#map=10/$latitude/$longitude"))
    runCatching { startActivity(geo) }.onFailure { runCatching { startActivity(web) } }
}
