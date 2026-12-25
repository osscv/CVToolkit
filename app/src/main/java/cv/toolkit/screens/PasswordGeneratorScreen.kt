package cv.toolkit.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.PasswordRating
import cv.toolkit.data.PasswordSet
import cv.toolkit.data.generatePassword
import cv.toolkit.data.generatedPasswordBits
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.AppFilterChip
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.theme.MonoText
import java.security.SecureRandom
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordGeneratorScreen(navController: NavController) {
    var length by rememberSaveable { mutableIntStateOf(16) }
    var count by rememberSaveable { mutableIntStateOf(1) }
    var chosen by rememberSaveable { mutableStateOf(PasswordSet.entries.map { it.name }) }
    var noLookalikes by rememberSaveable { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }

    val random = remember { SecureRandom() }
    val sets = PasswordSet.entries.filter { it.name in chosen }.toSet()
    // Always matches the settings above it. Never saved: passwords don't belong on disk.
    val passwords = remember(length, count, chosen, noLookalikes, round) {
        if (sets.isEmpty()) emptyList() else List(count) { generatePassword(length, sets, noLookalikes, random) }
    }

    ToolPage(stringResource(R.string.password_generator_title), { navController.popBackStack() }) {
        if (passwords.isEmpty()) {
            ErrorCard("Choose at least one kind of character.")
        } else {
            GeneratedPasswords(passwords, generatedPasswordBits(length, sets, noLookalikes))
        }
        SectionCard {
            AppSlider(
                label = "Length",
                value = length.toFloat(),
                onValueChange = { length = it.roundToInt() },
                valueText = "$length characters",
                valueRange = 4f..64f,
            )
            AppSlider(
                label = "How many",
                value = count.toFloat(),
                onValueChange = { count = it.roundToInt() },
                valueText = "$count",
                valueRange = 1f..10f,
                steps = 8,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PasswordSet.entries.forEach { set ->
                    AppFilterChip(
                        selected = set.name in chosen,
                        onClick = { chosen = if (set.name in chosen) chosen - set.name else chosen + set.name },
                        label = { Text(set.label) },
                    )
                }
            }
            SwitchRow("Skip look-alikes", noLookalikes, { noLookalikes = it }, subtitle = "Leaves out 0 O o 1 l I |")
            ActionButton(
                text = "Generate",
                onClick = { round++ },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Filled.Refresh,
                enabled = sets.isNotEmpty(),
            )
        }
    }
}

@Composable
private fun GeneratedPasswords(passwords: List<String>, bits: Double) {
    val context = LocalContext.current
    val rating = PasswordRating.of(bits)
    val color = checkColor(rating.level)
    SectionCard(
        title = if (passwords.size == 1) "Your password" else "Your passwords",
        trailing = {
            StatusBadge(rating.label, color)
            if (passwords.size > 1) {
                IconButton(onClick = { context.copySecret(passwords.joinToString("\n")) }) {
                    Icon(Icons.Filled.ContentCopy, "Copy all", Modifier.size(20.dp))
                }
            }
        },
    ) {
        Column {
            passwords.forEachIndexed { index, password ->
                if (index > 0) RowDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectionContainer(Modifier.weight(1f)) { Text(password, style = MonoText.Body) }
                    IconButton(onClick = { context.copySecret(password) }) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            "Copy password",
                            Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        ProgressBar((bits / 128).toFloat().coerceIn(0f, 1f), color = color)
        HintText("${bits.roundToInt()} bits of randomness. 70 or more is safe for important accounts.")
    }
}

val PasswordRating.level: CheckLevel
    get() = when (this) {
        PasswordRating.VERY_WEAK, PasswordRating.WEAK -> CheckLevel.BAD
        PasswordRating.FAIR -> CheckLevel.WARNING
        PasswordRating.GOOD, PasswordRating.STRONG, PasswordRating.VERY_STRONG -> CheckLevel.GOOD
    }

/** Copies without the preview Android 13 and newer would show on screen. */
private fun Context.copySecret(text: String) {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("password", text)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
}
