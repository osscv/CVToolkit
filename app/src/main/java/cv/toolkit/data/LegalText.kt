package cv.toolkit.data

import androidx.annotation.StringRes
import cv.toolkit.R

data class LegalSection(val heading: String, val body: String, val points: List<String> = emptyList())

data class LegalLink(val label: String, val url: String)

/**
 * The app's legal pages. They describe what the app really does: when a tool starts using a new
 * permission or online service, update [PRIVACY] and [SOURCES] and the date below.
 */
enum class LegalDocument(
    @param:StringRes val title: Int,
    val sections: List<LegalSection>,
    val links: List<LegalLink> = emptyList(),
) {
    PRIVACY(
        R.string.privacy_policy,
        listOf(
            LegalSection(
                "In short",
                "CV Toolkit has no accounts and no analytics of its own. Most tools work entirely on your phone. " +
                    "Tools that need the internet send only what the tool needs, to the service that answers it. " +
                    "Google shows the ads and handles data for them under its own policy.",
            ),
            LegalSection(
                "What stays on your phone",
                "This information is stored only by the app on your device:",
                listOf(
                    "Files, photos, PDFs, text, passwords and codes you work with in the tools.",
                    "Results of network scans, device information, sensor readings and saved notes.",
                    "IP lookup history, recent hosts, recent and pinned tools, language and theme.",
                ),
            ),
            LegalSection(
                "What is sent when you use online tools",
                "As with any internet connection, the service you contact sees your public IP address. In addition:",
                listOf(
                    "IP Lookup sends the address you look up, or your own public address, to ipinfo.dkly.net, a service run by the developer of this app. Cloudflare is used to detect your IPv4 and IPv6 addresses.",
                    "Ping, traceroute, port scan, DNS, WHOIS, SSL, HTTP and API tools contact the host or address you enter, and public DNS and WHOIS servers.",
                    "DNS Lookup and Traceroute send the names and addresses they look up to Google Public DNS (dns.google).",
                    "Speed and latency tests exchange test data with the servers listed in the tool. The upload test sends random data, never your files, to Cloudflare.",
                    "Open Data asks the public data portals of Malaysia, Sarawak, Singapore and Ireland for the data you open.",
                    "Maps load tiles from OpenStreetMap, which reveals the area you are viewing.",
                    "Currency Converter gets rates from open.er-api.com.",
                    "The update check reads a public file from GitHub.",
                ),
            ),
            LegalSection(
                "Permissions",
                "Android asks before the app can use these. You can refuse, or change your mind in system settings; only the related tools stop working.",
                listOf(
                    "Camera: scan QR codes and barcodes, and read camera details. Scanning happens on the device.",
                    "Location: show your position, sort stations near you, and scan Wi-Fi, which Android allows only with location access. Your location is not sent to the developer.",
                    "Nearby devices: find Bluetooth devices, and reach devices on your local network on Android 17 and later.",
                    "NFC: read tags you hold to the phone.",
                    "Notifications and background work: keep a speed test running and show its progress.",
                ),
            ),
            LegalSection(
                "Advertising",
                "Ads are provided by Google AdMob. Google and its partners may collect data such as your IP address, " +
                    "advertising ID, device information and how you interact with ads, and may use it to personalise ads. " +
                    "You can reset or delete your advertising ID, and turn off personalised ads, in your phone's Google settings.",
            ),
            LegalSection(
                "Google ML Kit",
                "Code scanning uses Google ML Kit on your device. Images are not uploaded, but ML Kit may send Google technical usage and performance information.",
            ),
            LegalSection(
                "Backups",
                "If Android backup is on, app settings may be saved to your Google account. IP lookup history is left out.",
            ),
            LegalSection(
                "Deleting your data",
                "Clear history inside a tool, or remove everything by clearing the app's storage in system settings or uninstalling the app.",
            ),
            LegalSection(
                "Changes and contact",
                "This policy is updated when the app changes. The current version is always in the app. For questions, contact the developer through www.dkly.net.",
            ),
        ),
        listOf(
            LegalLink("Google privacy policy", "https://policies.google.com/privacy"),
            LegalLink("How Google uses data in apps", "https://policies.google.com/technologies/partner-sites"),
            LegalLink("www.dkly.net", "https://www.dkly.net"),
        ),
    ),

    TERMS(
        R.string.terms_of_use,
        listOf(
            LegalSection("Agreement", "By using CV Toolkit, you agree to these terms. If you do not agree, please do not use the app."),
            LegalSection("Intended use", "This app is designed for legitimate network diagnostics, troubleshooting, everyday utility and educational purposes only."),
            LegalSection(
                "Responsible use",
                "Use this app only on networks and devices you own or have explicit permission to test. Unauthorised network scanning may be illegal where you live. You are responsible for how you use the tools. In particular, do not:",
                listOf(
                    "scan, test or overload systems without permission;",
                    "get around security, access controls or usage limits;",
                    "process files or personal data you have no right to use.",
                ),
            ),
            LegalSection("No warranty", "This app is provided \"as is\" without warranty of any kind. The developer is not responsible for any damages or legal issues arising from the use of this app, as far as the law allows."),
            LegalSection("Accuracy", "While we strive for accuracy, network information, test results and data may vary and should not be relied upon for critical decisions."),
            LegalSection("Third-party services", "Some features rely on third-party services, such as IP lookup, DNS, maps, open data and exchange rates. Their availability and accuracy are not guaranteed, and their own terms apply."),
            LegalSection("Your files", "Keep a copy of important files before converting, compressing or editing them. You keep all rights to your content."),
            LegalSection("Copyright", "Copyright © 2024-2026 Khoo Lay Yang. All rights reserved. Third-party software and data belong to their owners and are used under their licences."),
            LegalSection("Changes", "We may update these terms at any time. Continued use of the app means you accept the changes."),
        ),
    ),

    DISCLAIMER(
        R.string.disclaimer,
        listOf(
            LegalSection("Not an official app", "CV Toolkit is an independent app. It is not affiliated with, endorsed by or operated by any government, ministry, agency or transport operator. Open data is shown as published by its source and may be late, incomplete or later revised."),
            LegalSection("Weather, flood, lightning and air quality", "Do not rely on this app for safety decisions. Follow the official warnings and instructions of the authorities where you are."),
            LegalSection("Live transport", "Vehicle positions come from operators' feeds and can be delayed. Next stops and delays are estimates worked out from the timetable, not announcements by the operator. Do not use the map to decide whether it is safe to cross a railway line."),
            LegalSection("Money and statistics", "Exchange rates, dividends, interest rates, prices and economic figures are for information only. They are not financial, investment, tax or legal advice."),
            LegalSection("IP address location", "The location of an IP address is approximate and never shows a street address or identifies a person. Security signals can be wrong, and a missing signal does not mean an address is safe."),
            LegalSection("Network and security tools", "Speed, latency and signal results depend on your phone, network and the test server. Security, password and certificate checks point out common problems; they do not prove that something is secure."),
            LegalSection("Calculators, sensors and converters", "Check important results another way. Phone sensors are not calibrated instruments."),
            LegalSection("Names and trademarks", "Product names, logos and trademarks belong to their owners and are used only to identify them."),
        ),
    ),

    SOURCES(
        R.string.sources_licences,
        listOf(
            LegalSection(
                "Data",
                "This app would not be possible without these sources:",
                listOf(
                    "Malaysia: data.gov.my and OpenDOSM, under CC BY 4.0.",
                    "Sarawak: catalog.sarawak.gov.my, under the terms of the catalogue.",
                    "Singapore: data.gov.sg and Singapore government APIs, under the Singapore Open Data Licence.",
                    "Ireland: data.gov.ie. Each dataset states its own licence.",
                    "IP Address Lookup API and Data is provided by dklyDataHUB.",
                    "Currency rates: ExchangeRate-API (open.er-api.com).",
                    "Maps: © OpenStreetMap contributors, under the Open Database Licence.",
                ),
            ),
            LegalSection(
                "Open-source software",
                "",
                listOf(
                    "Apache License 2.0: Kotlin, AndroidX and Jetpack Compose, CameraX, Material Components, OkHttp, Gson, Coil, ZXing, Guava, PdfBox-Android, GTFS Realtime bindings.",
                    "BSD 3-Clause: Protocol Buffers.",
                    "BSD 2-Clause: Leaflet, © Volodymyr Agafonkin and CloudMade.",
                    "SIL Open Font License 1.1: Plus Jakarta Sans, © The Plus Jakarta Sans Project Authors.",
                ),
            ),
            LegalSection("Google services", "Google Mobile Ads and ML Kit are used under Google's terms of service."),
        ),
        listOf(
            LegalLink("data.gov.my terms", "https://data.gov.my"),
            LegalLink("Singapore Open Data Licence", "https://data.gov.sg/open-data-licence"),
            LegalLink("dklyDataHUB", "https://data.dkly.net"),
            LegalLink("ExchangeRate-API", "https://www.exchangerate-api.com"),
            LegalLink("OpenStreetMap copyright", "https://www.openstreetmap.org/copyright"),
            LegalLink("Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
            LegalLink("SIL Open Font License", "https://openfontlicense.org"),
        ),
    );

    companion object {
        const val LAST_UPDATED = "December 2026"

        fun of(name: String?): LegalDocument = entries.find { it.name.equals(name, ignoreCase = true) } ?: PRIVACY
    }
}
