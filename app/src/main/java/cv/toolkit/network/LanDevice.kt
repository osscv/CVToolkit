package cv.toolkit.network

enum class DeviceType(val label: String) {
    ROUTER("Router"),
    SWITCH("Switch"),
    ACCESS_POINT("Access point"),
    PHONE("Phone"),
    TABLET("Tablet"),
    LAPTOP("Laptop"),
    DESKTOP("Computer"),
    SMART_TV("Smart TV"),
    GAME_CONSOLE("Game console"),
    PRINTER("Printer"),
    CAMERA("Camera"),
    IOT("Smart home device"),
    NAS("Network storage"),
    MEDIA_PLAYER("Media player"),
    SMART_SPEAKER("Smart speaker"),
    WEARABLE("Wearable"),
    DEVICE("Device"),
}

data class LanDevice(
    val ip: String,
    val name: String? = null,
    val vendor: String? = null,
    val model: String? = null,
    val version: String? = null,
    val mac: String? = null,
    val latencyMs: Double? = null,
    val type: DeviceType = DeviceType.DEVICE,
) {
    /** The best thing to call it: its own name, else what it is. */
    val title: String
        get() = name ?: model ?: when {
            type == DeviceType.DEVICE -> vendor ?: "Unknown device"
            vendor == null -> type.label
            else -> "$vendor ${type.label.replaceFirstChar(Char::lowercase)}"
        }

    fun matches(query: String): Boolean =
        listOf(title, ip, name, vendor, model, mac, type.label).any { it?.contains(query, ignoreCase = true) == true }
}

// Checked in order: "android-tv" has to be a TV before "android" makes it a phone.
private val nameRules: List<Pair<DeviceType, Regex>> = listOf(
    DeviceType.SMART_TV to """(^|[^a-z])tv([^a-z]|$)|bravia|roku|firetv|chromecast|appletv|smarttv""",
    DeviceType.TABLET to """ipad|tablet|galaxy-tab|surface""",
    DeviceType.WEARABLE to """watch|fitbit|garmin""",
    DeviceType.PHONE to """iphone|android|galaxy|pixel|oneplus|huawei|xiaomi|redmi|oppo|vivo|phone""",
    DeviceType.LAPTOP to """macbook|laptop|notebook|thinkpad""",
    DeviceType.DESKTOP to """imac|macmini|mac-mini|desktop|(^|-)pc(-|$)""",
    DeviceType.GAME_CONSOLE to """playstation|(^|[^a-z])ps[45]|xbox|nintendo""",
    DeviceType.PRINTER to """printer|epson|canon|^hp[0-9-]|brother|xerox""",
    DeviceType.CAMERA to """camera|ipcam|(^|-)cam(-|$)|hikvision|dahua|reolink""",
    DeviceType.NAS to """(^|[^a-z])nas([^a-z]|$)|synology|qnap|diskstation""",
    DeviceType.SMART_SPEAKER to """(^|-)echo(-|$)|alexa|google-home|homepod|^nest-""",
    DeviceType.MEDIA_PLAYER to """sonos|plex|kodi|shield""",
).map { (type, pattern) -> type to Regex(pattern) }

private val vendorRules: Map<String, DeviceType> = listOf(
    DeviceType.ROUTER to "cisco,juniper,fortinet,tp-link,netgear,asus,d-link,linksys,mikrotik,ubiquiti",
    DeviceType.PRINTER to "hp,hewlett packard,canon,epson,brother,xerox,lexmark,ricoh,kyocera",
    DeviceType.PHONE to "samsung,xiaomi,huawei,oppo,vivo,oneplus,realme,motorola,nokia",
    DeviceType.CAMERA to "hikvision,dahua,axis,reolink,amcrest,foscam",
    DeviceType.NAS to "synology,qnap,buffalo,asustor",
    DeviceType.IOT to "espressif,tuya,raspberry pi",
    DeviceType.DESKTOP to "intel,dell,lenovo,acer,msi,gigabyte",
    DeviceType.GAME_CONSOLE to "nintendo",
    DeviceType.MEDIA_PLAYER to "sonos",
).flatMap { (type, vendors) -> vendors.split(',').map { it to type } }.toMap()

/** Best guess at what a device is: its name says most, then the ports it has open, then its maker. */
fun guessDeviceType(name: String?, vendor: String?, openPorts: Set<Int>): DeviceType {
    val lowerName = name?.lowercase().orEmpty()
    return nameRules.firstOrNull { (_, pattern) -> pattern.containsMatchIn(lowerName) }?.first
        ?: typeFromPorts(openPorts)
        ?: vendorRules[vendor?.lowercase()]
        ?: DeviceType.DEVICE
}

/** Ports worth trying on a device: each one hints at what it is. */
internal val identifyingPorts = listOf(
    22, 53, 80, 443, 445, 515, 548, 554, 631, 1883, 3689, 5000, 5001, 7000, 8096, 8291, 8883, 9100, 32400, 62078,
)

private fun typeFromPorts(open: Set<Int>): DeviceType? = when {
    open.any { it == 9100 || it == 515 || it == 631 } -> DeviceType.PRINTER
    62078 in open -> DeviceType.PHONE
    7000 in open && 3689 in open -> DeviceType.SMART_TV
    32400 in open || 8096 in open -> DeviceType.MEDIA_PLAYER
    5001 in open -> DeviceType.NAS
    554 in open && 53 !in open -> DeviceType.CAMERA
    1883 in open || 8883 in open -> DeviceType.IOT
    8291 in open -> DeviceType.ROUTER
    53 in open && (80 in open || 443 in open) -> DeviceType.ROUTER
    445 in open || 548 in open || open == setOf(22) -> DeviceType.DESKTOP
    else -> null
}

/** What a device's web server or discovery service says about it. */
data class DeviceDetails(
    val name: String? = null,
    val vendor: String? = null,
    val model: String? = null,
    val version: String? = null,
    val type: DeviceType? = null,
)

private class Brand(val vendor: String, val marks: List<String>, val models: String)

private val brands = listOf(
    Brand("TP-Link", listOf("tp-link", "tplink"), "TL-|Archer|Deco|RE|WR|WA"),
    Brand("ASUS", listOf("asus"), "RT-|ROG|ZenWiFi|TUF"),
    Brand("Netgear", listOf("netgear"), "RAX|RBK|WAX|XR|R|WNDR|WNR"),
    Brand("Linksys", listOf("linksys"), "EA|WRT|MR|MX"),
    Brand("D-Link", listOf("d-link", "dlink"), "DIR-|DAP-|DWR-|DSL-"),
    Brand("Cisco", listOf("cisco"), "RV|WAP|SG|SF"),
    Brand("Huawei", listOf("huawei"), "HG|WS|AX"),
    Brand("MikroTik", listOf("mikrotik", "routeros"), "RB|hAP|hEX|CCR|CRS"),
    Brand("Ubiquiti", listOf("ubiquiti", "unifi"), "UAP|USG|USW|UDM|U6|U7"),
    Brand("Synology", listOf("synology"), "DS|RS|RT"),
    Brand("QNAP", listOf("qnap"), "TS-|TVS-|TBS-"),
    Brand("Xiaomi", listOf("xiaomi", "miwifi"), "AX|AC|R"),
)

/** Reads the headers a device's web page answers with. A login box often carries the model name. */
fun parseHttpBanner(headers: String): DeviceDetails? {
    val lower = headers.lowercase()
    val brand = brands.firstOrNull { brand -> brand.marks.any { it in lower } }
    if (brand != null) {
        // A model number has a digit in it; without that check any word would pass for one.
        val model = Regex("""\b(?:${brand.models}) ?[A-Z0-9-]*\d[A-Z0-9-]*""", RegexOption.IGNORE_CASE).find(headers)
        return DeviceDetails(vendor = brand.vendor, model = model?.value?.uppercase())
    }
    val realm = Regex("realm=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(headers)?.groupValues?.get(1)
    return realm?.takeIf { it.isNotBlank() }?.let { DeviceDetails(name = it) }
}

/** Reads a Ubiquiti discovery answer: a 4-byte header, then fields of type, 2-byte length and value. */
fun parseUbiquitiReply(data: ByteArray, length: Int = data.size): DeviceDetails? {
    var name = ""
    var model = ""
    var version = ""
    var at = 4
    while (at + 3 <= length) {
        val field = data[at].toInt() and 0xFF
        val size = ((data[at + 1].toInt() and 0xFF) shl 8) or (data[at + 2].toInt() and 0xFF)
        at += 3
        if (at + size > length) break
        val text = String(data, at, size, Charsets.UTF_8).replace("\u0000", "").trim()
        when (field) {
            0x03 -> version = text
            0x0B -> name = text
            0x0C -> model = text
            0x14 -> if (model.isEmpty()) model = text
        }
        at += size
    }
    if (name.isEmpty() && model.isEmpty()) return null
    val type = when {
        Regex("UAP|U6|U7|NanoStation|LiteBeam|PowerBeam", RegexOption.IGNORE_CASE).containsMatchIn(model) -> DeviceType.ACCESS_POINT
        Regex("USW|US-", RegexOption.IGNORE_CASE).containsMatchIn(model) -> DeviceType.SWITCH
        Regex("USG|UDM|UXG", RegexOption.IGNORE_CASE).containsMatchIn(model) -> DeviceType.ROUTER
        else -> null
    }
    return DeviceDetails(name.ifEmpty { null }, "Ubiquiti", ubiquitiModelName(model), version.ifEmpty { null }, type)
}

private val ubiquitiNotes = listOf(
    "U7-Pro" to "Wi-Fi 7 access point",
    "U6-Pro" to "Wi-Fi 6 access point",
    "U6-LR" to "long-range access point",
    "U6-Lite" to "Wi-Fi 6 access point",
    "U6-Mesh" to "mesh access point",
    "USW-24" to "24-port switch",
    "USW-16" to "16-port switch",
    "USW-8" to "8-port switch",
    "US-8-60W" to "8-port PoE switch",
    "US-8-150W" to "8-port PoE switch",
    "US-16-150W" to "16-port PoE switch",
    "US-24" to "24-port switch",
    "US-48" to "48-port switch",
    "USG" to "security gateway",
    "UDM-Pro" to "Dream Machine Pro",
    "UDM-SE" to "Dream Machine SE",
    "UDM" to "Dream Machine",
    "UXG-Pro" to "next-gen gateway",
    "UA-Hub" to "access hub",
)

private fun ubiquitiModelName(model: String): String? {
    if (model.isEmpty()) return null
    val note = ubiquitiNotes.firstOrNull { (code, _) -> model.contains(code, ignoreCase = true) }?.second ?: return model
    return "$model ($note)"
}
