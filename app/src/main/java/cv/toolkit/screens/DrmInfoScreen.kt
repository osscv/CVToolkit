package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.device.Decoder
import cv.toolkit.device.DrmSystem
import cv.toolkit.device.FactGroup
import cv.toolkit.device.FormatSupport
import cv.toolkit.device.MediaSupport
import cv.toolkit.device.readMediaSupport
import cv.toolkit.device.subtitleFormats
import cv.toolkit.device.videoFormatName
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.extendedColors
import cv.toolkit.ui.theme.findActivity

private enum class MediaTab(val label: String) { VIDEO("Video"), AUDIO("Audio"), SUBTITLES("Subtitles") }

@Composable
fun DrmInfoScreen(navController: NavController) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { context.findActivity()?.let(AdMobManager::trackDrmCodesUsage) }
    val support by rememberReading { readMediaSupport() }
    var tab by rememberSaveable { mutableStateOf(MediaTab.VIDEO) }
    var query by rememberSaveable { mutableStateOf("") }

    ListPage(
        title = stringResource(R.string.drm_info_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(support != null) { support?.let(::mediaReport).orEmpty() } },
    ) {
        val media = support
        if (media == null) {
            item(key = "loading") { LoadingState(message = "Checking formats") }
            return@ListPage
        }
        section("verdict") { StreamingVerdict(media.widevineLevel, media.drmSystems) }
        for (system in media.drmSystems) section("drm-${system.name}") { InfoRowsCard(system.name, drmRows(system)) }
        section("tabs") { PillTabs(MediaTab.entries, tab, { tab = it }, Modifier.fillMaxWidth(), label = { it.label }) }
        when (tab) {
            MediaTab.VIDEO -> decoderList("Video decoders", media.decoders.filter { it.isVideo }, query) { query = it }
            MediaTab.AUDIO -> {
                formatList("Audio formats", media.audioFormats, "Supported", "Not supported")
                decoderList("Audio decoders", media.decoders.filter { it.isAudio }, query) { query = it }
            }
            MediaTab.SUBTITLES -> formatList(
                "Subtitle formats", subtitleFormats, "Built in", "Needs an app",
                "What Android's own player shows. Video players can add formats of their own.",
            )
        }
    }
}

@Composable
private fun StreamingVerdict(level: String?, systems: List<DrmSystem>) = when (level) {
    "L1" -> VerdictCard(CheckLevel.GOOD, "Ready for HD streaming", "Widevine L1 decodes protected video in hardware, which services ask for in HD and 4K.")
    "L2" -> VerdictCard(CheckLevel.WARNING, "Partly protected video", "Widevine L2 only protects the keys in hardware, so most services stay at standard quality.")
    "L3" -> VerdictCard(CheckLevel.WARNING, "Standard quality streaming", "Widevine L3 runs in software, so most services stop at 480p on this phone.")
    else -> if (systems.isEmpty()) {
        VerdictCard(CheckLevel.BAD, "No copy protection found", "Streaming services that protect their films won't play on this phone.")
    } else {
        VerdictCard(CheckLevel.INFO, "Security level unknown", "The phone doesn't say how well it protects streamed video.")
    }
}

private fun drmRows(system: DrmSystem): List<Pair<String, String?>> = listOf(
    "Vendor" to system.vendor,
    "Version" to system.version,
    "Security level" to when (system.securityLevel) {
        "L1" -> "L1, hardware"
        "L2" -> "L2, hardware keys"
        "L3" -> "L3, software"
        else -> system.securityLevel
    },
) + system.properties

private fun LazyListScope.decoderList(title: String, decoders: List<Decoder>, query: String, onQuery: (String) -> Unit) = cardRows(
    key = title,
    rows = decoders.distinctBy { it.name to it.type }.let { all -> if (decoders.size > SEARCH_FROM) all.filter { it.matches(query.trim()) } else all },
    rowKey = { "${it.name} ${it.type}" },
    header = {
        Text(title, style = MaterialTheme.typography.titleMedium)
        HintText(if (decoders.isEmpty()) "The phone doesn't list any." else "${decoders.count { it.isHardware }} of ${decoders.size} run in hardware, which saves battery.")
        if (decoders.size > SEARCH_FROM) SearchField(query, onQuery, "Search by format or name", Modifier.fillMaxWidth())
    },
) { DecoderRow(it) }

/** Longer lists get a search field. */
private const val SEARCH_FROM = 15

private fun Decoder.matches(query: String) = name.contains(query, ignoreCase = true) || formatLabel(this).contains(query, ignoreCase = true)

private fun formatLabel(decoder: Decoder) = if (decoder.isVideo) videoFormatName(decoder.type) else decoder.type.substringAfter('/')

@Composable
private fun DecoderRow(decoder: Decoder) {
    HostRow {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(formatLabel(decoder), style = MaterialTheme.typography.titleSmall)
            Text(decoder.name, style = MonoText.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val details = listOfNotNull(decoder.maxSize?.let { "Up to $it" }, "Protected video".takeIf { decoder.isSecure })
            if (details.isNotEmpty()) HintText(details.joinToString(" · "))
        }
        Spacer(Modifier.width(8.dp))
        StatusBadge(if (decoder.isHardware) "Hardware" else "Software", if (decoder.isHardware) extendedColors.success else extendedColors.info)
    }
}

private fun LazyListScope.formatList(title: String, formats: List<FormatSupport>, yes: String, no: String, note: String? = null) = cardRows(
    key = title,
    rows = formats,
    rowKey = { it.name },
    header = {
        Text(title, style = MaterialTheme.typography.titleMedium)
        HintText(note ?: "${formats.count { it.isSupported }} of ${formats.size} play on this phone.")
    },
) { format ->
    HostRow {
        Column(Modifier.weight(1f)) {
            Text(format.name, style = MaterialTheme.typography.titleSmall)
            Text(format.type, style = MonoText.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        StatusBadge(if (format.isSupported) yes else no, if (format.isSupported) extendedColors.success else extendedColors.warning)
    }
}

private fun mediaReport(media: MediaSupport): String = factsReport(
    "Video and audio support",
    media.drmSystems.map { FactGroup(it.name, drmRows(it)) } + listOf(
        FactGroup("Decoders", media.decoders.map { it.name to listOfNotNull(it.type, if (it.isHardware) "hardware" else "software", it.maxSize).joinToString(", ") }),
        FactGroup("Audio formats", media.audioFormats.map { it.name to if (it.isSupported) "Supported" else "Not supported" }),
        FactGroup("Subtitle formats", subtitleFormats.map { it.name to if (it.isSupported) "Built in" else "Needs an app" }),
    ),
)
