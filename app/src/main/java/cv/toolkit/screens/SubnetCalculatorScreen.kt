package cv.toolkit.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.network.Subnet
import cv.toolkit.network.ipv4ToBinary
import cv.toolkit.network.ipv4ToLong
import cv.toolkit.network.longToIpv4
import cv.toolkit.network.maskToPrefix
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.SectionCard
import java.util.Locale
import kotlin.math.roundToInt

private val commonPrefixes = listOf(8, 16) + (24..32)

@Composable
fun SubnetCalculatorScreen(navController: NavController) {
    var address by rememberSaveable { mutableStateOf("192.168.1.10") }
    var prefix by rememberSaveable { mutableIntStateOf(24) }
    val subnet = ipv4ToLong(address)?.let { Subnet(it, prefix) }

    ToolPage(
        title = stringResource(R.string.subnet_calc_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(enabled = subnet != null) { subnet?.let(::report).orEmpty() } },
    ) {
        SectionCard {
            AppTextField(
                value = address,
                onValueChange = { text ->
                    // A pasted "10.0.0.1/8" or "10.0.0.1/255.0.0.0" sets both.
                    val parts = text.trim().split('/')
                    address = parts.first().replace(',', '.').filter { it in '0'..'9' || it == '.' }.take(15)
                    val typed = parts.getOrNull(1).orEmpty()
                    (typed.toIntOrNull()?.takeIf { it in 0..32 } ?: maskToPrefix(typed))?.let { prefix = it }
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("IPv4 address") },
                placeholder = { Text("192.168.1.10") },
                trailingIcon = if (address.isEmpty()) null else {
                    { IconButton(onClick = { address = "" }) { Icon(Icons.Filled.Close, "Clear", Modifier.size(20.dp)) } }
                },
                supportingText = if (subnet != null || address.isEmpty()) null else {
                    { Text("Enter four numbers from 0 to 255, separated by dots") }
                },
                isError = subnet == null && address.isNotEmpty(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            )
            AppSlider(
                label = "Prefix length",
                value = prefix.toFloat(),
                onValueChange = { prefix = it.roundToInt() },
                valueText = "/$prefix",
                valueRange = 0f..32f,
                steps = 31,
            )
            ChipSelector(commonPrefixes, prefix, { prefix = it }) { "/$it" }
        }
        if (subnet != null) {
            HeroStat(label = "Usable hosts", value = grouped(subnet.usableHosts), period = subnet.cidr)
            InfoRowsCard("Range", rangeRows(subnet), mono = true)
            InfoRowsCard("Address", addressRows(subnet))
            InfoRowsCard("In binary", binaryRows(subnet), mono = true)
        }
        DataTable(
            title = "Common sizes",
            columns = listOf("Prefix", "Addresses", "Usable"),
            rows = (24..30).map { size ->
                val example = Subnet(0, size)
                DataRow("/$size", listOf(grouped(example.totalAddresses), grouped(example.usableHosts)), longToIpv4(example.mask))
            },
        )
    }
}

private fun grouped(count: Long): String = String.format(Locale.US, "%,d", count)

private fun rangeRows(subnet: Subnet): List<Pair<String, String>> = listOf(
    "Network" to longToIpv4(subnet.network),
    "First host" to longToIpv4(subnet.firstHost),
    "Last host" to longToIpv4(subnet.lastHost),
    "Broadcast" to longToIpv4(subnet.broadcast),
    "Subnet mask" to longToIpv4(subnet.mask),
    "Wildcard mask" to longToIpv4(subnet.wildcard),
)

private fun addressRows(subnet: Subnet): List<Pair<String, String>> = listOf(
    "Use" to subnet.scope,
    "Class" to subnet.addressClass,
    "All addresses" to grouped(subnet.totalAddresses),
)

private fun binaryRows(subnet: Subnet): List<Pair<String, String>> = listOf(
    "Address" to ipv4ToBinary(subnet.address),
    "Subnet mask" to ipv4ToBinary(subnet.mask),
    "Network" to ipv4ToBinary(subnet.network),
)

private fun report(subnet: Subnet): String = resultReport(
    heading = "Subnet of ${longToIpv4(subnet.address)}/${subnet.prefix}",
    rows = rangeRows(subnet) + ("Usable hosts" to grouped(subnet.usableHosts)) + addressRows(subnet) +
        binaryRows(subnet).map { (label, value) -> "$label in binary" to value },
)
