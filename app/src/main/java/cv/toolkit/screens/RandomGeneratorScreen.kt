package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.AppFilterChip
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.theme.NumberText
import java.math.BigDecimal
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.random.Random
import kotlin.random.asKotlinRandom

private enum class RandomKind(val label: String) {
    NUMBERS("Numbers"),
    STRINGS("Strings"),
    COLORS("Colors"),
    UUIDS("UUIDs"),
    DICE("Dice"),
}

private val secureRandom: Random = SecureRandom().asKotlinRandom()

@Composable
fun RandomGeneratorScreen(navController: NavController) {
    var kind by rememberSaveable { mutableStateOf(RandomKind.NUMBERS) }
    var results by rememberSaveable { mutableStateOf(HashMap<String, List<String>>()) }
    var dieSides by rememberSaveable { mutableIntStateOf(6) }
    val inputs = rememberSaveableStateHolder()
    val shown = results[kind.name].orEmpty()

    fun show(values: List<String>) {
        results = HashMap(results).apply { put(kind.name, values) }
    }

    ListPage(
        stringResource(R.string.random_generator_title),
        { navController.popBackStack() },
        actions = { ShareResultAction(shown.isNotEmpty()) { resultReport("Random ${if (kind == RandomKind.UUIDS) kind.label else kind.label.lowercase()}", listOf("" to shown.joinToString("\n"))) } },
    ) {
        section("kind") { ChipSelector(RandomKind.entries, kind, { kind = it }) { it.label } }
        section("input") {
            // Remembers what was typed for each kind while switching between them.
            inputs.SaveableStateProvider(kind.name) {
                SectionCard {
                    when (kind) {
                        RandomKind.NUMBERS -> NumbersInput(::show)
                        RandomKind.STRINGS -> StringsInput(::show)
                        RandomKind.COLORS -> CountInput("How many colors", "5", 50) { count ->
                            show(List(count) { String.format(Locale.US, "#%06X", secureRandom.nextInt(0x1000000)) })
                        }
                        RandomKind.UUIDS -> CountInput("How many UUIDs", "1", 100) { count -> show(List(count) { UUID.randomUUID().toString() }) }
                        RandomKind.DICE -> DiceInput(dieSides, {
                            dieSides = it
                            show(emptyList())
                        }, ::show)
                    }
                }
            }
        }
        when (kind) {
            RandomKind.DICE -> if (shown.isNotEmpty()) section("dice") { DiceResult(shown) }
            RandomKind.COLORS -> valueRows(countOf(shown.size, "color"), shown) { Swatch(it) }
            RandomKind.UUIDS -> valueRows(countOf(shown.size, "UUID"), shown)
            RandomKind.NUMBERS -> valueRows(countOf(shown.size, "number"), shown)
            RandomKind.STRINGS -> valueRows(countOf(shown.size, "string"), shown)
        }
    }
}

@Composable
private fun NumbersInput(onResult: (List<String>) -> Unit) {
    var lowest by rememberSaveable { mutableStateOf("1") }
    var highest by rememberSaveable { mutableStateOf("100") }
    var count by rememberSaveable { mutableStateOf("1") }
    var decimals by rememberSaveable { mutableStateOf(false) }
    var different by rememberSaveable { mutableStateOf(false) }
    var checked by rememberSaveable { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val low = parseDecimal(lowest)
    val high = parseDecimal(highest)
    val amount = countIn(count, 100)

    fun generate() {
        checked = true
        problem = null
        if (low == null || high == null || amount == null) return
        when (val outcome = randomNumbers(low, high, amount, decimals, different, secureRandom)) {
            is RandomNumbers.Made -> onResult(outcome.values)
            is RandomNumbers.Impossible -> problem = outcome.reason
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LimitField("Lowest", lowest, checked && low == null, Modifier.weight(1f)) { lowest = it }
        LimitField("Highest", highest, checked && high == null, Modifier.weight(1f)) { highest = it }
    }
    CountField("How many numbers", count, 100, checked, ::generate) { count = it }
    SwitchRow("Decimals", decimals, { decimals = it }, subtitle = "Four digits after the point")
    SwitchRow("No repeats", different, { different = it })
    problem?.let { ErrorCard(it) }
    ActionButton("Generate", ::generate, Modifier.fillMaxWidth())
}

@Composable
private fun LimitField(label: String, value: String, invalid: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    AppTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(label) },
        trailingIcon = { SignButton(value, onChange) },
        supportingText = if (invalid) {
            { Text("Enter a number") }
        } else null,
        isError = invalid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
    )
}

/** Input for the kinds that only need a number of results. */
@Composable
private fun CountInput(label: String, start: String, max: Int, onCount: (Int) -> Unit) {
    var count by rememberSaveable { mutableStateOf(start) }
    var checked by rememberSaveable { mutableStateOf(false) }
    fun generate() {
        checked = true
        countIn(count, max)?.let(onCount)
    }
    CountField(label, count, max, checked, ::generate) { count = it }
    ActionButton("Generate", ::generate, Modifier.fillMaxWidth())
}

private val characterSets = listOf(
    "A–Z" to "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
    "a–z" to "abcdefghijklmnopqrstuvwxyz",
    "0–9" to "0123456789",
    "Symbols" to "!@#$%^&*()_+-=[]{}|;:,.<>?",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StringsInput(onResult: (List<String>) -> Unit) {
    var length by rememberSaveable { mutableStateOf("16") }
    var count by rememberSaveable { mutableStateOf("1") }
    var sets by rememberSaveable { mutableStateOf(arrayListOf(0, 1, 2)) }
    var checked by rememberSaveable { mutableStateOf(false) }

    fun generate() {
        checked = true
        val size = countIn(length, 256)
        val amount = countIn(count, 100)
        if (size == null || amount == null || sets.isEmpty()) return
        val characters = sets.joinToString("") { characterSets[it].second }
        onResult(List(amount) { String(CharArray(size) { characters[secureRandom.nextInt(characters.length)] }) })
    }

    CountField("Length", length, 256, checked, ::generate) { length = it }
    CountField("How many strings", count, 100, checked, ::generate) { count = it }
    Labelled("Characters") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            characterSets.forEachIndexed { index, (name, _) ->
                AppFilterChip(
                    selected = index in sets,
                    onClick = { sets = ArrayList(if (index in sets) sets - index else (sets + index).sorted()) },
                    label = { Text(name) },
                )
            }
        }
        if (checked && sets.isEmpty()) {
            Text("Choose at least one", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
    ActionButton("Generate", ::generate, Modifier.fillMaxWidth())
}

@Composable
private fun DiceInput(sides: Int, onSides: (Int) -> Unit, onResult: (List<String>) -> Unit) {
    var count by rememberSaveable { mutableStateOf("2") }
    var checked by rememberSaveable { mutableStateOf(false) }
    fun roll() {
        checked = true
        val dice = countIn(count, 100) ?: return
        onResult(List(dice) { secureRandom.nextInt(1, sides + 1).toString() })
    }
    ChipSelector(listOf(4, 6, 8, 10, 12, 20), sides, onSides) { "d$it" }
    CountField("How many dice", count, 100, checked, ::roll) { count = it }
    ActionButton("Roll", ::roll, Modifier.fillMaxWidth())
}

@Composable
private fun DiceResult(rolls: List<String>) {
    val total = rolls.sumOf { it.toInt() }
    val each = rolls.joinToString(", ")
    ResultFigure("Total", "$total", note = countOf(rolls.size, "die", "dice"), copy = if (rolls.size > 1) "$each (Total: $total)" else each) {
        if (rolls.size > 1) Text(each, style = NumberText.Medium)
    }
}

@Composable
private fun Swatch(hex: String) {
    Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF000000 or hex.drop(1).toLong(16))))
}

// ─── Numbers ────────────────────────────────────────────────────────────────

internal sealed interface RandomNumbers {
    class Made(val values: List<String>) : RandomNumbers
    class Impossible(val reason: String) : RandomNumbers
}

private const val LARGEST_LIMIT = 1e14

/** Every value from [low] to [high] is equally likely, both ends included. Decimals have four digits. */
internal fun randomNumbers(low: Double, high: Double, count: Int, decimals: Boolean, different: Boolean, random: Random): RandomNumbers {
    if (low > high) return RandomNumbers.Impossible("The lowest number is above the highest one.")
    if (low < -LARGEST_LIMIT || high > LARGEST_LIMIT) return RandomNumbers.Impossible("Use limits with at most 14 digits.")
    // Decimals are drawn as whole ten-thousandths, which avoids rounding past the limits.
    val scale = if (decimals) 4 else 0
    val first = ceil(shift(low, scale)).toLong()
    val last = floor(shift(high, scale)).toLong()
    if (first > last) return RandomNumbers.Impossible("There is no whole number between these limits. Turn on decimals.")
    val possible = last - first + 1
    if (different && possible < count) {
        return RandomNumbers.Impossible("Only ${countOf(possible.toInt(), "different number")} can be drawn from this range.")
    }
    val drawn = if (different) {
        val seen = LinkedHashSet<Long>()
        while (seen.size < count) seen += random.nextLong(first, last + 1)
        seen.toList()
    } else {
        List(count) { random.nextLong(first, last + 1) }
    }
    return RandomNumbers.Made(drawn.map { BigDecimal.valueOf(it, scale).toPlainString() })
}

private fun shift(value: Double, digits: Int): Double = BigDecimal.valueOf(value).movePointRight(digits).toDouble()
