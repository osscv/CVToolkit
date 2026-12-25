package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.theme.MonoText
import java.math.BigInteger
import java.util.Locale

private const val OTHER_BASE = 0
private const val MAX_DIGITS = 1000

@Composable
fun NumberBaseConverterScreen(navController: NavController) {
    var input by rememberSaveable { mutableStateOf("255") }
    var chosen by rememberSaveable { mutableIntStateOf(10) }
    var otherBase by rememberSaveable { mutableIntStateOf(36) }
    var targetBase by rememberSaveable { mutableIntStateOf(12) }
    val base = if (chosen == OTHER_BASE) otherBase else chosen
    val number = parseInBase(input, base)
    val invalid = input.isNotBlank() && number == null

    fun report(value: BigInteger) = resultReport(
        "$input in base $base",
        listOf(2, 8, 10, 16, 36, targetBase).distinct().map { (if (it == 16) "Hexadecimal" else baseLabel(it)) to value.toString(it).uppercase(Locale.ROOT) },
    )

    ToolPage(
        stringResource(R.string.number_base_converter_title),
        { navController.popBackStack() },
        actions = { ShareResultAction(number != null) { number?.let(::report).orEmpty() } },
    ) {
        SectionCard {
            ChipSelector(listOf(10, 2, 16, 8, OTHER_BASE), chosen, { chosen = it }) { if (it == OTHER_BASE) "Other" else baseLabel(it) }
            if (chosen == OTHER_BASE) BaseField("Base of the number", otherBase) { otherBase = it }
            AppTextField(
                value = input,
                onValueChange = { input = it.take(MAX_DIGITS) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MonoText.Body,
                label = { Text("Number") },
                placeholder = { Text(BigInteger.valueOf(255).toString(base).uppercase(Locale.ROOT)) },
                trailingIcon = if (input.isEmpty()) null else {
                    { ClearButton { input = "" } }
                },
                supportingText = if (invalid) {
                    { Text("Base $base uses the digits ${digitRange(base)}") }
                } else null,
                isError = invalid,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    keyboardType = if (base <= 10) KeyboardType.Number else KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                maxLines = 6,
            )
        }
        if (number != null) {
            SectionCard(title = "Same number in other bases") {
                Column {
                    BaseRow("Binary", number, 2, 4, " ")
                    RowDivider()
                    BaseRow("Octal", number, 8, 3, " ")
                    RowDivider()
                    BaseRow("Decimal", number, 10, 3, ",")
                    RowDivider()
                    BaseRow("Hexadecimal", number, 16, 4, " ", prefix = "0x")
                    RowDivider()
                    BaseRow("Base 36", number, 36, 0, "")
                }
            }
            SectionCard {
                BaseField("Any other base", targetBase) { targetBase = it }
                BaseRow("Base $targetBase", number, targetBase, 0, "")
            }
            InfoRowsCard("Size", listOf("Length in binary" to countOf(number.abs().bitLength().coerceAtLeast(1), "bit")))
        }
    }
}

@Composable
private fun BaseRow(label: String, number: BigInteger, base: Int, group: Int, separator: String, prefix: String = "") {
    val digits = number.abs().toString(base).uppercase(Locale.ROOT)
    val sign = if (number.signum() < 0) "-" else ""
    CopyRow(label, sign + prefix + groupDigits(digits, group, separator), copy = sign + prefix + digits)
}

@Composable
private fun BaseField(label: String, base: Int, onSelect: (Int) -> Unit) {
    SelectField(label, (2..36).toList(), base, onSelect, Modifier.fillMaxWidth(), optionSupporting = { digitRange(it) }) { "Base $it" }
}

private fun baseLabel(base: Int) = when (base) {
    2 -> "Binary"
    8 -> "Octal"
    10 -> "Decimal"
    16 -> "Hex"
    else -> "Base $base"
}

private fun digitRange(base: Int): String = when {
    base <= 10 -> "0 to ${base - 1}"
    base == 11 -> "0 to 9 and A"
    else -> "0 to 9 and A to ${'A' + base - 11}"
}

private val basePrefixes = mapOf(2 to "0b", 8 to "0o", 16 to "0x")

/** Reads a whole number. Spaces, underscores, commas and the usual prefix of the base are allowed. */
internal fun parseInBase(text: String, base: Int): BigInteger? {
    var digits = text.filterNot { it.isWhitespace() || it == '_' || it == ',' }.replace('\u2212', '-').lowercase(Locale.ROOT)
    val negative = digits.startsWith("-")
    digits = digits.removePrefix("-")
    basePrefixes[base]?.let { digits = digits.removePrefix(it) }
    if (digits.isEmpty() || digits.any { Character.digit(it, base) < 0 }) return null
    val number = BigInteger(digits, base)
    return if (negative) number.negate() else number
}

/** Groups are counted from the right, like thousands. */
internal fun groupDigits(digits: String, size: Int, separator: String): String {
    if (size <= 0 || digits.length <= size) return digits
    val first = digits.length % size
    val groups = digits.drop(first).chunked(size)
    return (if (first > 0) listOf(digits.take(first)) + groups else groups).joinToString(separator)
}
