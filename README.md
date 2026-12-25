<div align="center">
  <img src="app/src/main/res/drawable/logo.png" alt="CV Toolkit" width="220"/>

  <h3>Network diagnostics, everyday tools and open data in one Android app</h3>

  [![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84.svg?logo=android&logoColor=white)](#build-it-yourself)
  [![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
  [![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4.svg)](https://developer.android.com/jetpack/compose)

  **[Download the APK](https://github.com/osscv/CVToolkit/raw/refs/heads/main/app/release/files/CVToolkit-V12-release.apk)** · [Build it yourself](#build-it-yourself) · [中文](README_CN.md)

  Copyright © 2024-2026 [Khoo Lay Yang](https://www.dkly.net). All rights reserved.<br>
  If you use this repository, you **must** keep all author attribution. See [License and attribution](#license-and-attribution).
</div>

<p align="center">
  <img src="docs/screenshots/home.png" width="24%" alt="Home screen with search, categories and connection status"/>
  <img src="docs/screenshots/ping.png" width="24%" alt="Ping test with live packet loss and latency statistics"/>
  <img src="docs/screenshots/transit.png" width="24%" alt="Live map of trains and buses in Malaysia"/>
  <img src="docs/screenshots/data.png" width="24%" alt="Open data page with key figures and a chart"/>
</p>

CV Toolkit puts 132 tools behind one search field: test a connection, look up an address, merge a PDF, convert a photo, or follow a train on its way. There is no account to create, and most tools work without a connection.

## Highlights

- **Ping with live statistics.** Packets sent and lost, loss in percent, and average, minimum and maximum latency update with every reply. Continuous Ping does the same for several hosts at once, with a graph.
- **Cloud and CDN latency.** Compare more than 300 regions of 14 providers, including AWS, Google Cloud, Azure, Cloudflare and Alibaba Cloud.
- **One host, every test.** Go straight from a device you found or an address you looked up to ping, traceroute, ports, DNS or WHOIS without typing it again.
- **Live transport map.** KTMB trains, Rapid KL, Rapid Penang, MRT feeder and myBAS buses on one map. Trains show their next stop and an estimated delay.
- **Open data you can read.** 35 pages turn official figures from Malaysia, Singapore and Ireland into key numbers and charts, plus catalogues to search thousands of datasets.
- **Files stay on the phone.** PDF, image, text, password and code tools work on the device.
- **18 languages**, light and dark theme. Some tool pages and the legal texts are in English only.

## Screenshots

<p align="center">
  <img src="docs/screenshots/tools.png" width="24%" alt="All tools grouped by purpose"/>
  <img src="docs/screenshots/ip.png" width="24%" alt="IP lookup with network and security details"/>
  <img src="docs/screenshots/open-data.png" width="24%" alt="Open data by country and subject"/>
  <img src="docs/screenshots/dark.png" width="24%" alt="A data page in the dark theme"/>
</p>

## All tools

<details open>
<summary><b>Network</b> (15)</summary>

| Tool | What it does |
| --- | --- |
| **Connection tests** | |
| Ping Test | Test Host Connectivity |
| Continuous Ping | Multi-Host Real-time Graph |
| Speed Test | Test Download/Upload Speed |
| Traceroute | Trace Network Path |
| DNS Benchmark | Compare DNS Provider Speeds |
| Cloud & CDN Latency | 14 Providers, 310 Regions |
| **Your network** | |
| Device Discovery | Scan Devices on Network |
| WiFi Analyzer | Signal Strength & Channels |
| Port Scanning | Scan Open Ports |
| Subnet Calculator | CIDR, Network Range, Hosts |
| IP Calculator | Convert IP Formats |
| **Look up** | |
| IP Lookup | Detailed IP Information |
| DNS Lookup | A, AAAA, CNAME Records |
| Whois Lookup | Domain Registration Info |
| SSL/TLS Checker | Certificate Details & Chain |

</details>

<details>
<summary><b>Device</b> (11)</summary>

| Tool | What it does |
| --- | --- |
| **This device** | |
| Device Info | System Information |
| Battery Info | Health, Temp, Voltage & Cycles |
| Storage Analyzer | Storage & RAM Breakdown |
| Display Info | Resolution, DPI, HDR & Refresh |
| Camera Info | Camera Specs & Capabilities |
| DRM & Codecs | DRM, Decoders & Formats |
| Security Audit | Device Security Check |
| **Sensors & radios** | |
| Sensor Dashboard | Real-time Sensor Readings |
| GPS / Location | Coordinates, Speed & Satellites |
| Bluetooth Scanner | Discover BT & BLE Devices |
| NFC Reader | Read & Display NFC Tags |

</details>

<details>
<summary><b>PDF</b> (8)</summary>

| Tool | What it does |
| --- | --- |
| **Read & organise** | |
| PDF Viewer | View & Navigate PDF Files |
| PDF Merge | Combine Multiple PDFs |
| PDF Split | Split PDF into Pages |
| Compress PDF | Reduce PDF File Size |
| PDF Password | Add/Remove PDF Protection |
| **Convert** | |
| Image to PDF | Convert Images to PDF |
| Slides to PDF | Convert Slides/PPT to PDF |
| PDF to Image | Extract Pages as Images |

</details>

<details>
<summary><b>Images</b> (18)</summary>

| Tool | What it does |
| --- | --- |
| **Edit** | |
| Image Cropper | Crop with Aspect Ratios |
| Rotate & Flip | Rotate 90/180/270 & Flip |
| Image Filters | Grayscale, Sepia, Blur & More |
| Image Watermark | Add Text/Image Watermarks |
| Background Remover | Remove Image Backgrounds |
| **Resize & convert** | |
| Compress Image | Reduce Image File Size |
| Image Resizer | Resize with Social Presets |
| Image Converter | Convert JPEG, PNG, WebP, BMP |
| Favicon Generator | Generate Multi-size Favicons |
| **Create** | |
| Photo Collage | Arrange Photos into Layouts |
| Meme Generator | Add Text to Images |
| GIF Maker | Images to GIF & Video to GIF |
| Screenshot Stitcher | Combine Screenshots into One |
| **Photo details** | |
| EXIF Viewer | View Image EXIF Metadata |
| EXIF Remover | Strip EXIF Data for Privacy |
| **Colour** | |
| Color Picker | Pick Colors from Images |
| Color Converter | HEX, RGB, HSL, CMYK |
| Color Palette | Generate Color Palettes |

</details>

<details>
<summary><b>Converters</b> (9)</summary>

| Tool | What it does |
| --- | --- |
| **Everyday** | |
| Unit Converter | Length, Weight, Data Size |
| Currency Converter | Real-time Exchange Rates |
| Date Calculator | Days Between, Age, Add/Sub |
| World Time | Global Time Zones |
| Scientific Calculator | Advanced Math Functions |
| **Technical** | |
| Unix Timestamp | Convert Timestamps |
| Number Base | Convert Between Bases 2-36 |
| UUID Generator | Generate UUID v1/v4/v5 |
| Aspect Ratio | Calculate & Scale Ratios |

</details>

<details>
<summary><b>Text & time</b> (9)</summary>

| Tool | What it does |
| --- | --- |
| **Text** | |
| Text Counter | Words, Characters, Lines |
| Case Converter | UPPER, lower, camel, snake |
| Text Diff | Compare Two Texts |
| Lorem Ipsum | Placeholder Text Generator |
| Typing Test | Practice & Test Typing Speed |
| **Notes & time** | |
| Note Pad | Quick Notes with Local Save |
| Pomodoro Timer | Focus Timer with Intervals |
| Stopwatch | Timer with Laps |
| Random Generator | Numbers, Strings, Colors, UUID |

</details>

<details>
<summary><b>Encoders</b> (8)</summary>

| Tool | What it does |
| --- | --- |
| JSON Formatter | Format, Minify & Validate |
| Base64 Tool | Encode/Decode Base64 |
| URL Encoder | Encode/Decode URLs |
| Base Converter | Text to Binary/Hex/Oct |
| Hex Encoder | Text to Hex & Back |
| ASCII Converter | Text to ASCII Values |
| JWT Decoder | Decode JWT Tokens |
| Image Base64 | Convert Images to/from Base64 |

</details>

<details>
<summary><b>Security</b> (6)</summary>

| Tool | What it does |
| --- | --- |
| Hash Generator | MD5, SHA-1/256/512 |
| Caesar/ROT Cipher | ROT13, Caesar, ROT47 |
| Morse Code | Text to Morse & Back |
| Password Generator | Generate Secure Passwords |
| Password Checker | Analyze Password Strength |
| File Hash | MD5, SHA, CRC32 & Metadata |

</details>

<details>
<summary><b>Web</b> (6)</summary>

| Tool | What it does |
| --- | --- |
| **Requests** | |
| API Tester | Save & Organize Requests |
| Custom Request | HTTP/CURL Request Builder |
| HTTP Headers | View Response Headers |
| **Websites** | |
| Robots.txt Analyzer | Fetch & Parse robots.txt |
| Sitemap Viewer | Parse XML Sitemaps |
| User Agent Parser | Parse Browser UA Strings |

</details>

<details>
<summary><b>Editors</b> (4)</summary>

| Tool | What it does |
| --- | --- |
| Text Editor | Create & Edit Text Files |
| Markdown Editor | Edit Markdown with Preview |
| Markdown Preview | Render Markdown in Real-time |
| SVG Viewer & Editor | View, Edit & Create SVG |

</details>

<details>
<summary><b>QR & barcodes</b> (3)</summary>

| Tool | What it does |
| --- | --- |
| QR Generator | Create QR Codes |
| Barcode Generator | Generate Various Barcodes |
| QR/Barcode Scanner | Scan QR Codes & Barcodes |

</details>

### Open data

<details>
<summary><b>Malaysia</b> (23)</summary>

| Tool | What it does |
| --- | --- |
| **Population & society** | |
| Population | State & District Breakdown |
| Births & Deaths | Demographic Trends |
| Birthday Explorer | MY Birth Stats by Date |
| Marriage Statistics | Annual Marriage Trends |
| Immigration | Foreign Arrivals Data |
| **Economy & finance** | |
| GDP & GNI | Economic Growth Trends |
| Fuel Prices | RON95, RON97 & Diesel |
| CPI & Inflation | Consumer Price Trends |
| Exchange Rates | BNM Monthly MYR Rates |
| Household Income | Income by State |
| Labour Market | Employment & Unemployment |
| EPF Dividend | Annual Dividend Rates |
| Interest Rates | OPR & Banking Rates |
| **Transport** | |
| Transit Tracker | Live Public Transport Map |
| Transport Ridership | Public Transport Usage |
| Vehicle Registration | Monthly Car Registrations |
| **Health** | |
| COVID-19 | Cases, Recovery & Trends |
| Blood Donations | Daily Donation Trends |
| **Environment & energy** | |
| Electricity | Consumption by Sector |
| MY Weather | Forecast, Warnings & Earthquakes |
| **Safety** | |
| Crime Statistics | Crime by Category & Year |
| **Catalogues** | |
| MY Data Catalogue | 360+ Government Datasets |
| Sarawak Data | 330+ Government Datasets |

</details>

<details>
<summary><b>Singapore</b> (11)</summary>

| Tool | What it does |
| --- | --- |
| **Weather & environment** | |
| SG Weather | 24hr & 4-Day Forecast |
| SG Air Quality | PSI, PM2.5 & UV Index |
| SG Environment | Temperature, Rainfall & Wind |
| SG Heat Stress | WBGT by Station |
| SG Lightning | Real-time Strike Map |
| SG Flood Alerts | Real-time Flood Warnings |
| **Transport** | |
| SG Taxi Availability | Live Taxi Positions Map |
| SG Carpark | Real-time Lot Availability |
| SG Traffic Cameras | Live Traffic Images |
| **Intellectual property** | |
| SG IP Applications | Design & Patent Lookup |
| **Catalogues** | |
| SG Data Catalogue | 5,600+ Government Datasets |

</details>

<details>
<summary><b>Ireland</b> (1)</summary>

| Tool | What it does |
| --- | --- |
| **Catalogues** | |
| IE Data Catalogue | 23,000+ Government Datasets |

</details>

## Build it yourself

You need:

| | |
| --- | --- |
| JDK | 17 or newer |
| Android SDK | Platform 37.2 (`compileSdk`), installed by Android Studio on first sync |
| Android Studio | A version that supports Android Gradle Plugin 9.5 |
| Phone or emulator | Android 7.0 (API 24) or newer |

**With Android Studio**

1. Clone the repository and open the `CVToolkit` folder.
2. Wait for the Gradle sync to finish.
3. Choose a device and press **Run**.

**From the command line**

```bash
git clone https://github.com/osscv/CVToolkit.git
cd CVToolkit
./gradlew assembleDebug
```

On Windows, use `gradlew.bat assembleDebug`. If Gradle can't find the Android SDK, create a file `local.properties` in the project folder with its path, for example `sdk.dir=/home/you/Android/Sdk`.

The app is written to `app/build/outputs/apk/debug/app-debug.apk`. To install it on a connected phone:

```bash
./gradlew installDebug
```

If Android refuses because the released app is already installed, uninstall that one first: the two are signed with different keys.

**Publishing your own version**

- Sign release builds with your own key: in Android Studio, **Build > Generate Signed App Bundle or APK**.
- Replace the AdMob IDs in `AndroidManifest.xml` and the `ads` package with your own.
- Keep the author attribution described below.

## How it is built

Kotlin and Jetpack Compose with Material 3, in one module:

| Folder in `app/src/main/java/cv/toolkit` | What is in it |
| --- | --- |
| `navigation/` | `ToolRegistry.kt` lists every tool once; home, search and categories follow from it |
| `screens/` | One file per tool |
| `ui/theme/`, `ui/components/` | Colours, type and the shared building blocks: cards, buttons, charts, host field |
| `network/`, `transit/`, `data/` | Protocols, the live transport feeds and the open-data client, without UI code |
| `imaging/`, `device/` | Reading, editing and saving pictures; battery, sensors, storage and other device facts |
| `ads/` | Banner and interstitial placement |

To add a tool, write its screen, give it a route in `NavGraph.kt` and add one line to `ToolRegistry.kt`.

**Tests**

```bash
./gradlew testDebugUnitTest
```

`ScreensTest` opens every screen and fails if one crashes. Add `-Dcvtoolkit.screenshots=<absolute folder>` to save a picture of each, and `-Dcvtoolkit.routes=ping_test,gdp` to limit it to some screens.

**Route names and lines on the transport map** come from a bundled file. To refresh it, download the GTFS files as described at the top of `tools/build_transit_routes.py` and run that script.

## Privacy

The app has no accounts and no analytics of its own. Tools that need the internet send only what they need to the service that answers: an address you look up goes to ipinfo.dkly.net, a ping goes to the host you enter, a map loads tiles from OpenStreetMap. Ads come from Google AdMob, which handles data under [Google's privacy policy](https://policies.google.com/privacy).

The full privacy policy, terms of use, disclaimer and data sources are in the app under **Settings**.

<details>
<summary>Permissions and what they are for</summary>

| Permission | Used for |
| --- | --- |
| Internet, network state | All online tools |
| Camera | Scanning codes, camera details |
| Location | GPS tool, distance to stations and vehicles, and Wi-Fi scans, which Android ties to location |
| Nearby devices, local network | Bluetooth scanner; reaching devices on your network on Android 17 and later |
| Wi-Fi state | Wi-Fi analyzer |
| NFC | Reading tags |
| Notifications, foreground service, battery optimisation | Keeping a speed test running in the background |

You can refuse any of them. Only the tools that need it stop working.
</details>

## Responsible use

Scan and test only networks and devices that you own or have explicit permission to test. Unauthorised scanning may be illegal where you live. The app is provided "as is", without warranty, and the developer is not responsible for misuse.

## Contributing

Bug reports, ideas and pull requests are welcome. For a bug, open an [issue](https://github.com/osscv/CVToolkit/issues) with the tool's name, your Android version and what you expected to happen.

1. Fork the project and create a branch.
2. Run `./gradlew testDebugUnitTest` before you push.
3. Open a pull request that says what changed and why.

By contributing, you agree to keep all author attributions and copyright notices, including the "About Author" section in the app.

## License and attribution

Copyright © 2024-2026 Khoo Lay Yang. All Rights Reserved.

This project is proprietary software. Unauthorized copying, distribution, modification, or use of this software is prohibited without explicit permission from the author.

If you use, fork, or modify this repository, you **must**:

1. **Keep all author attribution intact.** Do not remove or modify:
   - the copyright notice "Copyright © 2024-2026 Khoo Lay Yang"
   - the author information (name: Khoo Lay Yang, website: www.dkly.net)
   - the "Made with ❤️ by Khoo Lay Yang" footer in the README
   - the author credits in the app's "About Author" section
2. **Maintain the original author credits** in documentation files, source code headers or comments, application UI and About screens, and derivative works or forks.
3. **Give appropriate credit** when sharing or distributing the app, creating derivative works, using code snippets or substantial portions, or publishing modified versions.

**Removal or modification of author attribution is strictly prohibited and constitutes a violation of the copyright.**

For commercial use, licensing inquiries or permission requests, contact [www.dkly.net](https://www.dkly.net).

## Credits

- **Data:** [ipinfo.dkly.net](https://ipinfo.dkly.net), [data.gov.my](https://data.gov.my), [OpenDOSM](https://open.dosm.gov.my), [Sarawak Data](https://catalog.sarawak.gov.my), [data.gov.sg](https://data.gov.sg), [data.gov.ie](https://data.gov.ie), [ExchangeRate-API](https://www.exchangerate-api.com), © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors
- **Libraries:** [OkHttp](https://square.github.io/okhttp/), [Coil](https://coil-kt.github.io/coil/), [ZXing](https://github.com/zxing/zxing), [ML Kit](https://developers.google.com/ml-kit), [CameraX](https://developer.android.com/training/camerax), [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android), [Leaflet](https://leafletjs.com), [GTFS Realtime bindings](https://github.com/MobilityData/gtfs-realtime-bindings)
- **Typeface:** [Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans)

---

<div align="center">

**Made with ❤️ by Khoo Lay Yang** · [www.dkly.net](https://www.dkly.net)

</div>
