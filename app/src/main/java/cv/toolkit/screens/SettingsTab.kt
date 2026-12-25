package cv.toolkit.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cv.toolkit.BuildConfig
import cv.toolkit.R
import cv.toolkit.data.LegalDocument
import cv.toolkit.data.LocaleHelper
import cv.toolkit.data.ThemeHelper
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.TintedIcon

private data class LanguageOption(val tag: String, val nativeName: String, val englishName: String? = null)

private val languages = listOf(
    LanguageOption("en", "English"),
    LanguageOption("zh-CN", "简体中文", "Chinese (Simplified)"),
    LanguageOption("zh-TW", "繁體中文", "Chinese (Traditional)"),
    LanguageOption("ms", "Bahasa Melayu", "Malay"),
    LanguageOption("fr", "Français", "French"),
    LanguageOption("th", "ภาษาไทย", "Thai"),
    LanguageOption("hi", "हिन्दी", "Hindi"),
    LanguageOption("ko", "한국어", "Korean"),
    LanguageOption("ja", "日本語", "Japanese"),
    LanguageOption("es", "Español", "Spanish"),
    LanguageOption("pt-BR", "Português", "Portuguese"),
    LanguageOption("de", "Deutsch", "German"),
    LanguageOption("id", "Bahasa Indonesia", "Indonesian"),
    LanguageOption("vi", "Tiếng Việt", "Vietnamese"),
    LanguageOption("ar", "العربية", "Arabic"),
    LanguageOption("ru", "Русский", "Russian"),
    LanguageOption("it", "Italiano", "Italian"),
    LanguageOption("tr", "Türkçe", "Turkish"),
)

private val LegalDocument.icon: ImageVector
    get() = when (this) {
        LegalDocument.PRIVACY -> Icons.Filled.Policy
        LegalDocument.TERMS -> Icons.Filled.Gavel
        LegalDocument.DISCLAIMER -> Icons.Filled.ReportProblem
        LegalDocument.SOURCES -> Icons.AutoMirrored.Filled.LibraryBooks
    }

@Composable
fun SettingsTab(onOpenLegal: (LegalDocument) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val options = listOf(LanguageOption("system", stringResource(R.string.system_default))) + languages
    var language by remember { mutableStateOf(LocaleHelper.getSavedLanguage(context)) }
    var showAbout by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TabTitle(stringResource(R.string.settings_title))
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard(title = stringResource(R.string.settings_appearance)) {
                PillTabs(
                    options = listOf(ThemeHelper.THEME_SYSTEM, ThemeHelper.THEME_LIGHT, ThemeHelper.THEME_DARK),
                    selected = ThemeHelper.theme,
                    onSelect = { ThemeHelper.saveTheme(context, it) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = {
                        Icon(
                            when (it) {
                                ThemeHelper.THEME_LIGHT -> Icons.Filled.LightMode
                                ThemeHelper.THEME_DARK -> Icons.Filled.DarkMode
                                else -> Icons.Filled.BrightnessAuto
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    label = {
                        resources.getString(
                            when (it) {
                                ThemeHelper.THEME_LIGHT -> R.string.theme_light
                                ThemeHelper.THEME_DARK -> R.string.theme_dark
                                else -> R.string.theme_system
                            },
                        )
                    },
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Row(
                        Modifier.fillMaxWidth().toggleable(ThemeHelper.dynamicColor, role = Role.Switch) {
                            ThemeHelper.saveDynamicColor(context, it)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(stringResource(R.string.settings_dynamic), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.settings_dynamic_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = ThemeHelper.dynamicColor, onCheckedChange = null)
                    }
                }
            }

            SelectField(
                label = stringResource(R.string.language_title),
                options = options,
                selected = options.firstOrNull { it.tag == language } ?: options.first(),
                onSelect = {
                    if (it.tag != language) {
                        language = it.tag
                        LocaleHelper.changeLanguage(context, it.tag)
                    }
                },
                leadingIcon = Icons.Filled.Language,
                optionSupporting = { it.englishName },
                optionLabel = { it.nativeName },
            )

            AppCard(Modifier.fillMaxWidth()) {
                LegalDocument.entries.forEachIndexed { index, document ->
                    ListRow(
                        title = stringResource(document.title),
                        onClick = { onOpenLegal(document) },
                        leading = { TintedIcon(document.icon, MaterialTheme.colorScheme.primary) },
                        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline) },
                    )
                    if (index < LegalDocument.entries.lastIndex) RowDivider(Modifier.padding(start = 70.dp, end = 14.dp))
                }
            }

            AppCard(Modifier.fillMaxWidth()) {
                ListRow(
                    title = stringResource(R.string.about_author),
                    subtitle = "Khoo Lay Yang · www.dkly.net",
                    onClick = { showAbout = true },
                    leading = { TintedIcon(Icons.Filled.Person, MaterialTheme.colorScheme.primary) },
                )
            }

            Text(
                "${stringResource(R.string.app_name)} · ${stringResource(R.string.settings_version)} ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
            )
        }
    }

    if (showAbout) AboutDialog { showAbout = false }
}
