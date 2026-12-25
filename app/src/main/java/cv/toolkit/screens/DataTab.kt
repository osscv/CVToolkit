package cv.toolkit.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cv.toolkit.R
import cv.toolkit.navigation.DataCountry
import cv.toolkit.navigation.Tool
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.ChipSelector

@Composable
fun FlagIcon(country: DataCountry, size: Dp = 28.dp) {
    Image(
        painterResource(country.flag),
        contentDescription = null,
        // The ring keeps white flag stripes from melting into a white card.
        modifier = Modifier.size(size).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        contentScale = ContentScale.Crop,
    )
}

/** Open data: choose a country, then a subject, then a dataset. */
@Composable
fun DataTab(country: DataCountry, onCountryChange: (DataCountry) -> Unit, onOpen: (Tool) -> Unit) {
    val resources = LocalResources.current
    var topic by rememberSaveable(country) { mutableStateOf<Int?>(null) }
    val catalogues = country.topics.filter { it.isCatalogue }.flatMap { it.tools }
    val topics = country.topics.filterNot { it.isCatalogue }

    Column(Modifier.fillMaxSize()) {
        TabTitle(stringResource(R.string.home_open_data))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DataCountry.entries.forEach { option ->
                CountryTile(option, option == country, { onCountryChange(option) }, Modifier.weight(1f))
            }
        }
        if (topics.size > 1) {
            Spacer(Modifier.height(14.dp))
            ChipSelector(
                options = listOf<Int?>(null) + topics.map { it.label },
                selected = topic,
                onSelect = { topic = it },
                contentPadding = PaddingValues(horizontal = 16.dp),
                label = { resources.getString(it ?: R.string.category_all) },
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
        ) {
            if (topic == null) {
                item(key = "catalogues") {
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        catalogues.forEach { tool ->
                            CatalogueCard(tool, { onOpen(tool) }, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
            topics.filter { topic == null || it.label == topic }.forEach { group ->
                toolGroup("topic-${group.label}", resources.getString(group.label), group.tools, onOpen)
            }
            item(key = "source") {
                Text(
                    "Source: ${country.source}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun CountryTile(country: DataCountry, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = MaterialTheme.shapes.medium
    Surface(
        modifier = modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = onClick),
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlagIcon(country)
                Spacer(Modifier.weight(1f))
                Text(
                    country.tools.size.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(country.label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(10.sp, MaterialTheme.typography.titleSmall.fontSize, 0.5.sp),
            )
        }
    }
}

/** The way into a country's full catalogue; stands out from the ready-made dashboards below it. */
@Composable
private fun CatalogueCard(tool: Tool, onClick: () -> Unit, modifier: Modifier) {
    AppCard(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(tool.icon, null, Modifier.size(26.dp))
                Spacer(Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(tool.title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(tool.description), style = MaterialTheme.typography.bodySmall)
        }
    }
}
