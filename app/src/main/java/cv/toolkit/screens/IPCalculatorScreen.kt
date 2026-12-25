package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.theme.MonoText
import java.util.Locale

internal enum class Ipv4Format(val label: String, val example: String, val help: String, val keyboard: KeyboardType) {
    DECIMAL("Decimal", "192.168.1.1", "Four numbers from 0 to 255 with dots between them", KeyboardType.Decimal),
    BINARY("Binary", "11000000.10101000.00000001.00000001", "32 digits, 0 or 1. Dots are optional.", KeyboardType.Decimal),
    HEX("Hex", "C0.A8.01.01", "8 digits, 0 to 9 and A to F. Dots are optional.", KeyboardType.Ascii),
    INTEGER("Integer", "3232235777", "A whole number from 0 to 4294967295", KeyboardType.Number),
}

@Composable
fun IPCalculatorScreen(navController: NavController) {
    var format by rememberSaveable { mutableStateOf(Ipv4Format.DECIMAL) }
    var input by rememberSaveable { mutableStateOf(Ipv4Format.DECIMAL.example) }
    val address = parseIpv4(input, format)
    val invalid = input.isNotBlank() && address == null

    val kind = address?.let(::ipv4Kind)
    val written = address?.let(::writtenForms).orEmpty()
    val type = if (address == null) emptyList() else listOf("Use" to kind?.name, "Range" to kind?.range, "Class" to ipv4Class(address))

    ToolPage(
        stringResource(R.string.ip_calc_title),
        { navController.popBackStack() },
        actions = { ShareResultAction(address != null) { resultReport("IP address $input", written + type) } },
    ) {
        SectionCard {
            ChipSelector(Ipv4Format.entries, format, { next ->
                // The address stays the same, only the way it is written changes.
                input = address?.let { formatIpv4(it, next) } ?: ""
                format = next
            }) { it.label }
            AppTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MonoText.Body,
                label = { Text("IPv4 address") },
                placeholder = { Text(format.example) },
                trailingIcon = if (input.isEmpty()) null else {
                    { ClearButton { input = "" } }
                },
                supportingText = { Text(format.help) },
                isError = invalid,
                keyboardOptions = KeyboardOptions(keyboardType = format.keyboard, imeAction = ImeAction.Done),
                singleLine = format != Ipv4Format.BINARY,
            )
        }
        if (address != null) {
            CopyRowsCard("Written as", written)
            InfoRowsCard("Type", type)
            SectionCard(title = "Octets") {
                ByteTable(octetsOf(address))
            }
        }
        SectionCard(title = "Common mask values") {
            ByteTable(listOf(255, 254, 252, 248, 240, 224, 192, 128, 0))
            HintText("Bits from left to right are worth 128, 64, 32, 16, 8, 4, 2 and 1.")
        }
    }
}

private fun writtenForms(address: Long): List<Pair<String, String>> = listOf(
    "Decimal" to formatIpv4(address, Ipv4Format.DECIMAL),
    "Binary" to formatIpv4(address, Ipv4Format.BINARY),
    "Binary without dots" to formatIpv4(address, Ipv4Format.BINARY).replace(".", ""),
    "Hexadecimal" to "0x" + formatIpv4(address, Ipv4Format.HEX).replace(".", ""),
    "Hexadecimal with dots" to formatIpv4(address, Ipv4Format.HEX),
    "Integer" to address.toString(),
    "Octal" to octetsOf(address).joinToString(".") { it.toString(8).padStart(3, '0') },
)

@Composable
private fun ByteTable(values: List<Int>) {
    Column {
        ByteRow("Decimal", "Hex", "Binary", MaterialTheme.typography.labelMedium, MaterialTheme.colorScheme.onSurfaceVariant)
        values.forEach { value ->
            RowDivider()
            ByteRow(
                "$value",
                String.format(Locale.US, "%02X", value),
                value.toString(2).padStart(8, '0'),
                MonoText.Body,
                MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ByteRow(decimal: String, hex: String, binary: String, style: TextStyle, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(decimal, Modifier.weight(1f), style = style, color = color)
        Text(hex, Modifier.weight(0.8f), style = style, color = color, textAlign = TextAlign.End)
        Text(binary, Modifier.weight(1.6f), style = style, color = color, textAlign = TextAlign.End)
    }
}

// ─── Addresses ──────────────────────────────────────────────────────────────

/** The address as a number from 0 to 4294967295, or null when [text] isn't one in this [format]. */
internal fun parseIpv4(text: String, format: Ipv4Format): Long? {
    // Number keyboards in some languages only offer a comma.
    val compact = text.filterNot { it.isWhitespace() }.replace(',', '.')
    return when (format) {
        Ipv4Format.DECIMAL -> {
            val parts = compact.split('.')
            if (parts.size != 4) return null
            joinOctets(parts.map { it.toOctet(10, 3) ?: return null })
        }
        Ipv4Format.BINARY -> digitsToOctets(compact, 2, 8)
        Ipv4Format.HEX -> digitsToOctets(compact.removePrefix("0x").removePrefix("0X"), 16, 2)
        Ipv4Format.INTEGER -> compact.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toLongOrNull()?.takeIf { it in 0..0xFFFFFFFFL }
    }
}

/** With dots each part may drop its leading zeros; without them every digit is needed. */
private fun digitsToOctets(text: String, radix: Int, width: Int): Long? {
    val parts = if ('.' in text) text.split('.') else {
        if (text.length != width * 4) return null
        text.chunked(width)
    }
    if (parts.size != 4) return null
    return joinOctets(parts.map { it.toOctet(radix, width) ?: return null })
}

private fun String.toOctet(radix: Int, maxLength: Int): Int? {
    if (isEmpty() || length > maxLength || any { Character.digit(it, radix) < 0 }) return null
    return toInt(radix).takeIf { it in 0..255 }
}

private fun joinOctets(octets: List<Int>): Long = octets.fold(0L) { sum, octet -> (sum shl 8) or octet.toLong() }

internal fun octetsOf(address: Long): List<Int> = listOf(24, 16, 8, 0).map { ((address shr it) and 0xFF).toInt() }

internal fun formatIpv4(address: Long, format: Ipv4Format): String = when (format) {
    Ipv4Format.DECIMAL -> octetsOf(address).joinToString(".")
    Ipv4Format.BINARY -> octetsOf(address).joinToString(".") { it.toString(2).padStart(8, '0') }
    Ipv4Format.HEX -> octetsOf(address).joinToString(".") { String.format(Locale.US, "%02X", it) }
    Ipv4Format.INTEGER -> address.toString()
}

internal data class Ipv4Kind(val name: String, val range: String? = null)

private class SpecialRange(val network: String, val prefix: Int, val name: String)

// The first match wins, so narrow ranges stand before the wide ones around them.
private val specialRanges = listOf(
    SpecialRange("0.0.0.0", 32, "Unspecified address"),
    SpecialRange("0.0.0.0", 8, "This network"),
    SpecialRange("10.0.0.0", 8, "Private (RFC 1918)"),
    SpecialRange("100.64.0.0", 10, "Carrier-grade NAT (RFC 6598)"),
    SpecialRange("127.0.0.0", 8, "Loopback"),
    SpecialRange("169.254.0.0", 16, "Link-local (APIPA)"),
    SpecialRange("172.16.0.0", 12, "Private (RFC 1918)"),
    SpecialRange("192.0.0.0", 24, "IETF protocol assignments"),
    SpecialRange("192.0.2.0", 24, "Documentation (TEST-NET-1)"),
    SpecialRange("192.168.0.0", 16, "Private (RFC 1918)"),
    SpecialRange("198.18.0.0", 15, "Benchmarking (RFC 2544)"),
    SpecialRange("198.51.100.0", 24, "Documentation (TEST-NET-2)"),
    SpecialRange("203.0.113.0", 24, "Documentation (TEST-NET-3)"),
    SpecialRange("224.0.0.0", 4, "Multicast"),
    SpecialRange("255.255.255.255", 32, "Limited broadcast"),
    SpecialRange("240.0.0.0", 4, "Reserved for future use"),
)

internal fun ipv4Kind(address: Long): Ipv4Kind {
    val match = specialRanges.firstOrNull {
        val network = parseIpv4(it.network, Ipv4Format.DECIMAL) ?: return@firstOrNull false
        (address shr (32 - it.prefix)) == (network shr (32 - it.prefix))
    } ?: return Ipv4Kind("Public")
    return Ipv4Kind(match.name, "${match.network}/${match.prefix}")
}

internal fun ipv4Class(address: Long): String = when (octetsOf(address)[0]) {
    in 0..127 -> "A (0–127)"
    in 128..191 -> "B (128–191)"
    in 192..223 -> "C (192–223)"
    in 224..239 -> "D, multicast (224–239)"
    else -> "E, reserved (240–255)"
}
