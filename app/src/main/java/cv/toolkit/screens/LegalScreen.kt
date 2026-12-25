package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cv.toolkit.data.LegalDocument
import cv.toolkit.data.LegalSection
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.ToolScaffold

@Composable
fun LegalScreen(document: LegalDocument, onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    ToolScaffold(title = stringResource(document.title), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            AppCard(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Column(Modifier.padding(20.dp), Arrangement.spacedBy(22.dp)) {
                        document.sections.forEach { Section(it) }
                    }
                }
            }
            if (document.links.isNotEmpty()) {
                AppCard(Modifier.fillMaxWidth()) {
                    document.links.forEachIndexed { index, link ->
                        ListRow(
                            title = link.label,
                            onClick = { runCatching { uriHandler.openUri(link.url) } },
                            trailing = {
                                Icon(
                                    Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.outline,
                                )
                            },
                        )
                        if (index < document.links.lastIndex) RowDivider(Modifier.padding(horizontal = 14.dp))
                    }
                }
            }
            Text(
                "Last updated: ${LegalDocument.LAST_UPDATED}",
                Modifier.padding(start = 4.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Section(section: LegalSection) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(section.heading, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (section.body.isNotEmpty()) {
            Text(section.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        section.points.forEach { point ->
            Row {
                Text("•", Modifier.width(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Text(point, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
