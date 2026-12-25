package cv.toolkit.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cv.toolkit.R
import cv.toolkit.ads.InlineBannerCard
import cv.toolkit.data.NetworkStatus
import cv.toolkit.data.ToolPrefs
import cv.toolkit.data.Transport
import cv.toolkit.data.rememberNetworkStatus
import cv.toolkit.navigation.DataCountry
import cv.toolkit.navigation.Screen
import cv.toolkit.navigation.Tool
import cv.toolkit.navigation.ToolCategory
import cv.toolkit.navigation.ToolRegistry
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.TintedIcon
import cv.toolkit.ui.theme.extendedColors

@Composable
fun HomeTab(
    onOpen: (Tool) -> Unit,
    onSearch: () -> Unit,
    onCategory: (ToolCategory) -> Unit,
    onCountry: (DataCountry) -> Unit,
) {
    val status by rememberNetworkStatus()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        HomeHeader(onSearch)
        CategoryShortcuts(onCategory)
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ConnectionCard(status, onOpen)
            RecentCard(onOpen)
            InlineBannerCard()
            SectionTitle(stringResource(R.string.home_open_data))
            CountryCard(onCountry)
        }
    }
}

@Composable
private fun HomeHeader(onSearch: () -> Unit) {
    val background = MaterialTheme.colorScheme.background
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(extendedColors.headerTint, background)))
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 18.dp),
    ) {
        Image(
            painterResource(R.drawable.logo),
            contentDescription = stringResource(R.string.app_name),
            modifier = Modifier.height(44.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(18.dp))
        Surface(onClick = onSearch, shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.search_all),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CategoryShortcuts(onCategory: (ToolCategory) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
        ToolCategory.entries.forEach { category ->
            Column(
                Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button) { onCategory(category) }
                    .width(80.dp)
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.size(58.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(category.icon, null, Modifier.size(26.dp), tint = category.accent.color())
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-2).dp),
                    ) {
                        Text(
                            category.tools.size.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.defaultMinSize(minWidth = 20.dp).padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(category.label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ConnectionCard(status: NetworkStatus, onOpen: (Tool) -> Unit) {
    val offline = status.transport == Transport.NONE
    val (icon, name) = when (status.transport) {
        Transport.WIFI -> Icons.Filled.Wifi to stringResource(R.string.transport_wifi)
        Transport.CELLULAR -> Icons.Filled.SignalCellularAlt to stringResource(R.string.transport_mobile)
        Transport.ETHERNET -> Icons.Filled.Cable to stringResource(R.string.transport_ethernet)
        Transport.VPN -> Icons.Filled.VpnKey to "VPN"
        Transport.OTHER -> Icons.Filled.Language to stringResource(R.string.home_connection)
        Transport.NONE -> Icons.Filled.CloudOff to stringResource(R.string.home_connection)
    }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIcon(icon, if (offline) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            when {
                offline -> StatusBadge(stringResource(R.string.home_offline), extendedColors.danger)
                status.validated -> StatusBadge(stringResource(R.string.home_online), extendedColors.success)
                else -> StatusBadge(stringResource(R.string.home_limited), extendedColors.warning)
            }
        }
        if (!offline) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddressCell(stringResource(R.string.label_local_ip), status.localIp, Modifier.weight(1f))
                AddressCell(stringResource(R.string.label_gateway), status.gateway, Modifier.weight(1f))
                AddressCell("DNS", status.dns, Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Screen.SpeedTest, Screen.PingTest, Screen.NetworkScan)
                .mapNotNull { ToolRegistry.find(it.route) }
                .forEach { tool -> QuickAction(tool, { onOpen(tool) }, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun AddressCell(label: String, value: String?, modifier: Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(
            value ?: "–",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
    }
}

@Composable
private fun QuickAction(tool: Tool, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(tool.icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(tool.title),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(7.sp, MaterialTheme.typography.labelSmall.fontSize, 0.5.sp),
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentCard(onOpen: (Tool) -> Unit) {
    val prefs = ToolPrefs.get(LocalContext.current)
    val resources = LocalResources.current
    var showPinned by rememberSaveable { mutableStateOf(prefs.recent.isEmpty() && prefs.pinned.isNotEmpty()) }
    val tools = (if (showPinned) prefs.pinned else prefs.recent).mapNotNull(ToolRegistry::find)
    AppCard(Modifier.fillMaxWidth()) {
        PillTabs(
            options = listOf(false, true),
            selected = showPinned,
            onSelect = { showPinned = it },
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            label = { resources.getString(if (it) R.string.home_pinned else R.string.home_recent) },
        )
        if (tools.isEmpty()) {
            Text(
                stringResource(if (showPinned) R.string.home_pinned_empty else R.string.home_recent_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 26.dp),
            )
        } else {
            tools.forEachIndexed { index, tool ->
                if (index > 0) RowDivider(Modifier.padding(start = 70.dp, end = 14.dp))
                ToolRow(tool, onOpen)
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun CountryCard(onCountry: (DataCountry) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DataCountry.entries.forEach { country ->
            AppCard(onClick = { onCountry(country) }, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FlagIcon(country, 34.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(country.label),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        country.source,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
