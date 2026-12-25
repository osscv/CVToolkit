package cv.toolkit.screens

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
import androidx.compose.ui.text.input.KeyboardType
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import kotlin.math.round

/** [factor] and [offset] lead to the base unit: base = value × factor + offset. */
internal class MeasureUnit(val name: String, val symbol: String, val factor: Double, val offset: Double = 0.0)

internal enum class Measure(val label: String, val units: List<MeasureUnit>, val lowest: Double = Double.NEGATIVE_INFINITY) {
    LENGTH("Length", listOf(
        MeasureUnit("Metre", "m", 1.0),
        MeasureUnit("Kilometre", "km", 1000.0),
        MeasureUnit("Centimetre", "cm", 0.01),
        MeasureUnit("Millimetre", "mm", 0.001),
        MeasureUnit("Mile", "mi", 1609.344),
        MeasureUnit("Yard", "yd", 0.9144),
        MeasureUnit("Foot", "ft", 0.3048),
        MeasureUnit("Inch", "in", 0.0254),
        MeasureUnit("Nautical mile", "nmi", 1852.0),
    )),
    WEIGHT("Weight", listOf(
        MeasureUnit("Kilogram", "kg", 1.0),
        MeasureUnit("Gram", "g", 0.001),
        MeasureUnit("Milligram", "mg", 0.000001),
        MeasureUnit("Tonne", "t", 1000.0),
        MeasureUnit("Pound", "lb", 0.45359237),
        MeasureUnit("Ounce", "oz", 0.028349523125),
        MeasureUnit("Stone", "st", 6.35029318),
    )),
    TEMPERATURE("Temperature", listOf(
        MeasureUnit("Celsius", "°C", 1.0),
        MeasureUnit("Fahrenheit", "°F", 5.0 / 9.0, -160.0 / 9.0),
        MeasureUnit("Kelvin", "K", 1.0, -273.15),
    ), lowest = -273.15),
    DATA("Data size", listOf(
        MeasureUnit("Byte", "B", 1.0),
        MeasureUnit("Kilobyte (1,024 B)", "KB", 1024.0),
        MeasureUnit("Megabyte (1,024 KB)", "MB", 1048576.0),
        MeasureUnit("Gigabyte (1,024 MB)", "GB", 1073741824.0),
        MeasureUnit("Terabyte (1,024 GB)", "TB", 1099511627776.0),
        MeasureUnit("Bit", "bit", 0.125),
        MeasureUnit("Kilobit (1,024 bit)", "Kb", 128.0),
        MeasureUnit("Megabit (1,024 Kb)", "Mb", 131072.0),
    )),
    TIME("Time", listOf(
        MeasureUnit("Second", "s", 1.0),
        MeasureUnit("Millisecond", "ms", 0.001),
        MeasureUnit("Minute", "min", 60.0),
        MeasureUnit("Hour", "h", 3600.0),
        MeasureUnit("Day", "d", 86400.0),
        MeasureUnit("Week", "wk", 604800.0),
        MeasureUnit("Month (30 days)", "mo", 2592000.0),
        MeasureUnit("Year (365 days)", "yr", 31536000.0),
    )),
    AREA("Area", listOf(
        MeasureUnit("Square metre", "m²", 1.0),
        MeasureUnit("Square kilometre", "km²", 1000000.0),
        MeasureUnit("Hectare", "ha", 10000.0),
        MeasureUnit("Acre", "ac", 4046.8564224),
        MeasureUnit("Square foot", "ft²", 0.09290304),
        MeasureUnit("Square inch", "in²", 0.00064516),
    )),
    VOLUME("Volume", listOf(
        MeasureUnit("Litre", "L", 1.0),
        MeasureUnit("Millilitre", "mL", 0.001),
        MeasureUnit("Cubic metre", "m³", 1000.0),
        MeasureUnit("US gallon", "gal", 3.785411784),
        MeasureUnit("US quart", "qt", 0.946352946),
        MeasureUnit("US pint", "pt", 0.473176473),
        MeasureUnit("US cup", "cup", 0.2365882365),
        MeasureUnit("US fluid ounce", "fl oz", 0.0295735295625),
    )),
}

/** Converts [value], or returns null when it lies below the lowest possible one (absolute zero). */
internal fun convertUnit(value: Double, from: MeasureUnit, to: MeasureUnit, measure: Measure): Double? {
    if (from.offset == 0.0 && to.offset == 0.0) {
        return if (value < measure.lowest) null else value * from.factor / to.factor
    }
    val base = value * from.factor + from.offset
    if (base < measure.lowest - 1e-9) return null
    // Adding offsets leaves noise in the last digits, which would show as 5.7e-14 instead of 0.
    return round((base - to.offset) / to.factor * 1e9) / 1e9
}

@Composable
fun UnitConverterScreen(navController: NavController) {
    var measure by rememberSaveable { mutableStateOf(Measure.LENGTH) }
    var input by rememberSaveable { mutableStateOf("1") }
    var from by rememberSaveable { mutableIntStateOf(0) }
    var to by rememberSaveable { mutableIntStateOf(1) }

    val source = measure.units[from]
    val target = measure.units[to]
    val value = parseDecimal(input)
    val result = value?.let { convertUnit(it, source, target, measure) }
    val problem = when {
        input.isBlank() -> null
        value == null -> "Enter a number, like 12.5"
        result == null -> "Nothing can be colder than ${formatDecimal((measure.lowest - source.offset) / source.factor)} ${source.symbol}"
        else -> null
    }

    val title = value?.let { "${formatDecimal(it)} ${source.symbol} is" }.orEmpty()
    val answer = result?.let { "${formatDecimal(it)} ${target.symbol}" }.orEmpty()
    val others = if (value == null || result == null) emptyList() else measure.units.filter { it !== source && it !== target }.map { unit ->
        unit.name to convertUnit(value, source, unit, measure)?.let { "${formatDecimal(it, 7)} ${unit.symbol}" }
    }

    ToolPage(
        stringResource(R.string.unit_converter_title),
        { navController.popBackStack() },
        actions = { ShareResultAction(result != null) { resultReport("$title $answer", others) } },
    ) {
        ChipSelector(Measure.entries, measure, {
            measure = it
            from = 0
            to = 1
        }) { it.label }
        SectionCard {
            AppTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Amount") },
                placeholder = { Text("12.5") },
                suffix = { Text(source.symbol) },
                trailingIcon = when {
                    measure == Measure.TEMPERATURE -> {
                        { SignButton(input) { input = it } }
                    }
                    input.isEmpty() -> null
                    else -> {
                        { ClearButton { input = "" } }
                    }
                },
                supportingText = problem?.let { { Text(it) } },
                isError = problem != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            )
            SwapFields(
                onSwap = { from = to.also { to = from } },
                from = { UnitField("From", measure, from) { from = it } },
                to = { UnitField("To", measure, to) { to = it } },
            )
        }
        if (result != null) {
            ResultFigure(title, answer, copy = formatDecimal(result, grouping = false))
            InfoRowsCard("In other units", others)
        }
    }
}

@Composable
private fun UnitField(label: String, measure: Measure, selected: Int, onSelect: (Int) -> Unit) {
    SelectField(
        label = label,
        options = measure.units.indices.toList(),
        selected = selected,
        onSelect = onSelect,
        modifier = Modifier.fillMaxWidth(),
        optionSupporting = { measure.units[it].symbol },
        optionLabel = { measure.units[it].name },
    )
}
