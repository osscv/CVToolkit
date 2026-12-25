package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.theme.NumberText
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

internal data class Ratio(val width: Long, val height: Long) {
    val value: Double get() = width.toDouble() / height
    override fun toString() = "$width:$height"
}

private val commonRatios = listOf(
    Ratio(16, 9), Ratio(9, 16), Ratio(1, 1), Ratio(4, 3), Ratio(3, 4), Ratio(3, 2), Ratio(2, 3), Ratio(16, 10), Ratio(21, 9),
)

private class CommonSize(val name: String, val width: Int, val height: Int)

private val commonSizes = listOf(
    CommonSize("HD", 1280, 720),
    CommonSize("Full HD", 1920, 1080),
    CommonSize("2K", 2560, 1440),
    CommonSize("4K", 3840, 2160),
    CommonSize("Instagram post", 1080, 1080),
    CommonSize("Story", 1080, 1920),
)

@Composable
fun AspectRatioCalculatorScreen(navController: NavController) {
    var width by rememberSaveable { mutableStateOf("1920") }
    var height by rememberSaveable { mutableStateOf("1080") }
    var ratioWidth by rememberSaveable { mutableStateOf("16") }
    var ratioHeight by rememberSaveable { mutableStateOf("9") }
    var locked by rememberSaveable { mutableStateOf(true) }
    var heightLeads by rememberSaveable { mutableStateOf(false) }

    /** Keeps the side that was typed last and works out the other one. */
    fun follow() {
        if (!locked) return
        val wide = positive(ratioWidth) ?: return
        val high = positive(ratioHeight) ?: return
        if (heightLeads) {
            width = positive(height)?.let { sideText(it * wide / high) } ?: ""
        } else {
            height = positive(width)?.let { sideText(it * high / wide) } ?: ""
        }
    }

    fun lockTo(ratio: Ratio) {
        ratioWidth = ratio.width.toString()
        ratioHeight = ratio.height.toString()
        locked = true
        follow()
    }

    val wide = positive(width)
    val high = positive(height)
    val sizeRatio = if (wide != null && high != null) simplifyRatio(wide, high) else null
    val lockedRatio = simplifyRatio(positive(ratioWidth), positive(ratioHeight))
    // Computed sides are rounded, so while the ratio is locked it is shown as it was chosen.
    val ratio = if (locked) lockedRatio else sizeRatio
    val ratioName = ratio?.let { (commonRatios.firstOrNull { common -> sameRatio(common, it) } ?: it).toString() }

    ToolPage(
        stringResource(R.string.aspect_ratio_calc_title),
        { navController.popBackStack() },
        actions = {
            ShareResultAction(ratioName != null) {
                resultReport("Aspect ratio", listOf("Size" to if (sizeRatio == null) null else "$width × $height", "Ratio" to ratioName))
            }
        },
    ) {
        SectionCard {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                SideField("Width", width, Modifier.weight(1f), "1920") {
                    width = it
                    heightLeads = false
                    follow()
                }
                IconButton(onClick = {
                    width = height.also { height = width }
                    ratioWidth = ratioHeight.also { ratioHeight = ratioWidth }
                    heightLeads = !heightLeads
                }) { Icon(Icons.Filled.SwapHoriz, "Swap width and height", Modifier.size(20.dp)) }
                SideField("Height", height, Modifier.weight(1f), "1080") {
                    height = it
                    heightLeads = true
                    follow()
                }
            }
            SwitchRow(
                "Keep the ratio",
                locked,
                {
                    if (it && sizeRatio != null) lockTo(sizeRatio) else locked = it
                },
                subtitle = "Changing one side changes the other",
            )
            if (locked) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SideField("Ratio width", ratioWidth, Modifier.weight(1f), "16") {
                        ratioWidth = it
                        follow()
                    }
                    SideField("Ratio height", ratioHeight, Modifier.weight(1f), "9") {
                        ratioHeight = it
                        follow()
                    }
                }
            }
            ChipSelector(commonRatios, commonRatios.firstOrNull { sameRatio(it, ratio) }, { choice -> if (choice != null) lockTo(choice) }) { it.toString() }
        }
        if (ratio != null && ratioName != null) {
            ResultFigure("Ratio", ratioName, note = ratioNote(ratio)) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    // Very long shapes are drawn a little shorter, or nothing would be left to see.
                    Box(
                        Modifier
                            .aspectRatio(ratio.value.coerceIn(0.05, 20.0).toFloat())
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
        }
        RowsCard("Common sizes") {
            commonSizes.forEachIndexed { index, size ->
                if (index > 0) RowDivider(Modifier.padding(horizontal = 16.dp))
                HostRow(onClick = {
                    width = size.width.toString()
                    height = size.height.toString()
                    heightLeads = false
                    simplifyRatio(size.width.toDouble(), size.height.toDouble())?.let { lockTo(it) }
                }) {
                    Text(size.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text("${size.width} × ${size.height}", style = NumberText.Small)
                }
            }
        }
    }
}

@Composable
private fun SideField(label: String, value: String, modifier: Modifier, placeholder: String, onChange: (String) -> Unit) {
    val invalid = value.isNotBlank() && positive(value) == null
    AppTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(label, maxLines = 1) },
        placeholder = { Text(placeholder) },
        supportingText = if (invalid) {
            { Text("Enter a number above 0") }
        } else null,
        isError = invalid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
    )
}

private fun positive(text: String): Double? = parseDecimal(text)?.takeIf { it > 0 && it < 1e9 }

/** A side with at most two decimals. */
internal fun sideText(value: Double): String =
    BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** Smallest whole numbers with the same proportions; decimals like 2.35 × 1 work too. */
internal fun simplifyRatio(width: Double?, height: Double?): Ratio? {
    if (width == null || height == null || width <= 0 || height <= 0) return null
    val a = BigDecimal.valueOf(width).setScale(4, RoundingMode.HALF_UP).unscaledValue()
    val b = BigDecimal.valueOf(height).setScale(4, RoundingMode.HALF_UP).unscaledValue()
    if (a.signum() == 0 || b.signum() == 0) return null
    val divisor = a.gcd(b)
    return Ratio(a.divide(divisor).toLong(), b.divide(divisor).toLong())
}

private fun sameRatio(a: Ratio, b: Ratio?) = b != null && a.width * b.height == a.height * b.width

private fun ratioNote(ratio: Ratio): String {
    val value = String.format(Locale.US, "%.3f : 1", ratio.value)
    if (commonRatios.any { sameRatio(it, ratio) }) return value
    val near = commonRatios.minByOrNull { abs(it.value / ratio.value - 1) } ?: return value
    return if (abs(near.value / ratio.value - 1) < 0.015) "$value, close to $near" else value
}
