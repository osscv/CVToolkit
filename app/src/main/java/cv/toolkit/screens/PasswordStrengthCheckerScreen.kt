package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.PasswordReport
import cv.toolkit.data.analyzePassword
import cv.toolkit.data.crackTimeText
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RankedBars
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import kotlin.math.roundToInt

@Composable
fun PasswordStrengthCheckerScreen(navController: NavController) {
    // Kept in memory only: saved state is written to disk.
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val report = remember(password) { if (password.isEmpty()) null else analyzePassword(password) }

    ToolPage(stringResource(R.string.password_strength_checker_title), { navController.popBackStack() }) {
        SectionCard {
            AppTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Password") },
                trailingIcon = {
                    Row {
                        if (password.isNotEmpty()) {
                            IconButton(onClick = { password = "" }) { Icon(Icons.Filled.Close, "Clear", Modifier.size(20.dp)) }
                        }
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                if (visible) "Hide password" else "Show password",
                                Modifier.size(20.dp),
                            )
                        }
                    }
                },
                supportingText = { Text("Checked on this phone. It is never sent or stored.") },
                singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
            )
        }
        if (report != null) PasswordResult(report)
    }
}

@Composable
private fun PasswordResult(report: PasswordReport) {
    val rating = report.rating
    VerdictCard(
        level = rating.level,
        title = rating.label,
        message = if (report.isCommon) {
            "This is one of the first passwords an attacker tries."
        } else {
            "Guessing it would take ${crackTimeText(report.crackSeconds)} at 10 billion guesses a second."
        },
    ) {
        ProgressBar((report.bits / 100).toFloat().coerceIn(0.02f, 1f), color = checkColor(rating.level))
    }
    StatGrid(
        listOf(
            Stat("Length", "${report.length}", note = if (report.length == 1) "character" else "characters"),
            Stat("Entropy", "${report.bits.roundToInt()} bits", note = "after patterns"),
            Stat("Different characters", "${report.unique}", note = "of ${report.length}"),
            Stat("Character pool", "${report.poolSize}", note = "possible per position"),
        ),
    )
    SectionCard(title = "Made up of") {
        val parts = listOf(
            "Uppercase" to report.upper,
            "Lowercase" to report.lower,
            "Digits" to report.digits,
            "Symbols" to report.symbols,
            "Spaces" to report.spaces,
        )
        RankedBars(parts.filter { it.second > 0 }.map { ChartPoint(it.first, it.second.toFloat()) }, valueFormat = { "${it.roundToInt()}" })
    }
    SectionCard(title = "Checks") {
        Column {
            passwordChecks(report).forEachIndexed { index, check ->
                if (index > 0) RowDivider()
                CheckRow(
                    level = if (check.passed) CheckLevel.GOOD else CheckLevel.WARNING,
                    title = check.title,
                    detail = check.detail,
                    status = if (check.passed) "Yes" else "No",
                )
            }
        }
    }
}

private class PasswordCheckItem(val title: String, val passed: Boolean, val detail: String)

private fun passwordChecks(report: PasswordReport): List<PasswordCheckItem> {
    fun found(count: Int) = if (count == 0) "None" else "$count found"
    return listOf(
        PasswordCheckItem("At least 8 characters", report.length >= 8, "It has ${report.length}"),
        PasswordCheckItem("At least 12 characters", report.length >= 12, "Length helps more than symbols"),
        PasswordCheckItem("Uppercase letters", report.upper > 0, found(report.upper)),
        PasswordCheckItem("Lowercase letters", report.lower > 0, found(report.lower)),
        PasswordCheckItem("Numbers", report.digits > 0, found(report.digits)),
        PasswordCheckItem("Symbols", report.symbols > 0, found(report.symbols)),
        PasswordCheckItem("No repeats", !report.hasRepeats, if (report.hasRepeats) "The same character four times in a row" else "Nothing like aaaa"),
        PasswordCheckItem("No sequences", !report.hasSequence, if (report.hasSequence) "A run like 1234 or qwer" else "Nothing like 1234 or qwer"),
        PasswordCheckItem("Not a common password", !report.isCommon, if (report.isCommon) "On the list of common passwords" else "Not on the list of common passwords"),
        PasswordCheckItem(
            "Varied characters",
            report.unique * 2 >= report.length,
            "${report.unique} of ${report.length} are different",
        ),
    )
}
