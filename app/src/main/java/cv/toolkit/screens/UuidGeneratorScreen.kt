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
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.theme.MonoText
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private enum class UuidKind(val label: String) {
    RANDOM("Random (v4)"),
    ORDERED("Time-ordered (v7)"),
    TIME("Time-based (v1)"),
    NAME("Name-based (v5)"),
}

private enum class UuidNamespace(val label: String, val id: String?) {
    DNS("Domain name (DNS)", "6ba7b810-9dad-11d1-80b4-00c04fd430c8"),
    URL("Web address (URL)", "6ba7b811-9dad-11d1-80b4-00c04fd430c8"),
    OID("Object identifier (OID)", "6ba7b812-9dad-11d1-80b4-00c04fd430c8"),
    X500("X.500 name", "6ba7b814-9dad-11d1-80b4-00c04fd430c8"),
    CUSTOM("Own namespace", null),
}

private const val MAX_UUIDS = 20

@Composable
fun UuidGeneratorScreen(navController: NavController) {
    var kind by rememberSaveable { mutableStateOf(UuidKind.RANDOM) }
    var count by rememberSaveable { mutableIntStateOf(1) }
    var made by rememberSaveable { mutableStateOf(makeUuids(UuidKind.RANDOM, 1)) }
    var uppercase by rememberSaveable { mutableStateOf(false) }
    var noDashes by rememberSaveable { mutableStateOf(false) }
    var namespace by rememberSaveable { mutableStateOf(UuidNamespace.DNS) }
    var ownNamespace by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }

    val values = if (kind == UuidKind.NAME) {
        val space = namespace.id ?: ownNamespace.trim()
        if (space.isEmpty() || name.isEmpty()) emptyList() else listOf(uuidV5(namespaceOf(space), name).toString())
    } else {
        made
    }
    val styled = values.map { styledUuid(it, uppercase, noDashes) }

    ListPage(
        stringResource(R.string.uuid_generator_title),
        { navController.popBackStack() },
        actions = { ShareResultAction(styled.isNotEmpty()) { resultReport("UUIDs", listOf("" to styled.joinToString("\n"))) } },
    ) {
        section("input") {
            SectionCard {
                ChipSelector(UuidKind.entries, kind, {
                    kind = it
                    made = makeUuids(it, count)
                }) { it.label }
                if (kind == UuidKind.NAME) {
                    SelectField("Namespace", UuidNamespace.entries, namespace, { namespace = it }, Modifier.fillMaxWidth()) { it.label }
                    if (namespace == UuidNamespace.CUSTOM) {
                        AppTextField(
                            value = ownNamespace,
                            onValueChange = { ownNamespace = it },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MonoText.Body,
                            label = { Text("Namespace UUID or text") },
                            placeholder = { Text("6ba7b810-9dad-11d1-80b4-00c04fd430c8") },
                            supportingText = { Text("Text that isn't a UUID is turned into one first") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        )
                    }
                    AppTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Name") },
                        placeholder = { Text(if (namespace == UuidNamespace.URL) "https://example.com/page" else "example.com") },
                        supportingText = { Text("The same name always gives the same UUID") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    )
                } else {
                    AppSlider(
                        "How many",
                        count.toFloat(),
                        { count = it.roundToInt() },
                        "$count",
                        valueRange = 1f..MAX_UUIDS.toFloat(),
                        steps = MAX_UUIDS - 2,
                    )
                }
                Column {
                    SwitchRow("Capital letters", uppercase, { uppercase = it })
                    SwitchRow("Without dashes", noDashes, { noDashes = it })
                }
                if (kind != UuidKind.NAME) {
                    ActionButton("Generate", { made = makeUuids(kind, count) }, Modifier.fillMaxWidth())
                }
            }
        }
        valueRows(countOf(styled.size, "UUID"), styled)
    }
}

internal fun styledUuid(uuid: String, uppercase: Boolean, noDashes: Boolean): String {
    val text = if (noDashes) uuid.replace("-", "") else uuid
    return if (uppercase) text.uppercase(Locale.ROOT) else text.lowercase(Locale.ROOT)
}

private val uuidRandom = SecureRandom()

private fun makeUuids(kind: UuidKind, count: Int): List<String> {
    val now = System.currentTimeMillis()
    return when (kind) {
        UuidKind.RANDOM -> List(count) { UUID.randomUUID().toString() }
        UuidKind.ORDERED -> List(count) { uuidV7(now, uuidRandom.nextLong(), uuidRandom.nextLong()) }.sorted().map { it.toString() }
        UuidKind.TIME -> {
            // A random node instead of the phone's hardware address, which the standard allows
            // when its multicast bit is set.
            val node = (uuidRandom.nextLong() and 0xFFFFFFFFFFFFL) or 0x010000000000L
            val clock = uuidRandom.nextInt(0x4000)
            List(count) { uuidV1(now, it, clock, node).toString() }
        }
        UuidKind.NAME -> emptyList()
    }
}

// 100-nanosecond steps between 15 Oct 1582, where UUID time starts, and 1 Jan 1970.
private const val UUID_EPOCH_OFFSET = 0x01B21DD213814000L

/** [step] keeps UUIDs made in the same millisecond apart. */
internal fun uuidV1(millis: Long, step: Int, clock: Int, node: Long): UUID {
    val ticks = millis * 10_000 + step + UUID_EPOCH_OFFSET
    val high = (ticks shl 32) or ((ticks ushr 32 and 0xFFFF) shl 16) or 0x1000 or (ticks ushr 48 and 0x0FFF)
    val low = Long.MIN_VALUE or ((clock and 0x3FFF).toLong() shl 48) or (node and 0xFFFFFFFFFFFFL)
    return UUID(high, low)
}

internal fun uuidV7(millis: Long, randomA: Long, randomB: Long): UUID =
    UUID((millis shl 16) or 0x7000 or (randomA and 0x0FFF), Long.MIN_VALUE or (randomB and 0x3FFFFFFFFFFFFFFFL))

internal fun uuidV5(namespace: UUID, name: String): UUID {
    val sha = MessageDigest.getInstance("SHA-1")
    sha.update(ByteBuffer.allocate(16).putLong(namespace.mostSignificantBits).putLong(namespace.leastSignificantBits).array())
    val hash = ByteBuffer.wrap(sha.digest(name.toByteArray()))
    val high = (hash.getLong() and 0xF000L.inv()) or 0x5000L
    val low = (hash.getLong() and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE
    return UUID(high, low)
}

private val uuidPattern = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

internal fun namespaceOf(text: String): UUID =
    if (uuidPattern.matches(text)) UUID.fromString(text) else UUID.nameUUIDFromBytes(text.toByteArray())
