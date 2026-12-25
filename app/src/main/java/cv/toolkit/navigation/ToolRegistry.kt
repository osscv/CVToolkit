package cv.toolkit.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import cv.toolkit.R

/** One entry in the app: where it lives, what it is called, and how it looks in lists. */
data class Tool(
    val screen: Screen,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    val icon: ImageVector,
) {
    val route: String get() = screen.route
}

/** Tools inside a category that serve the same purpose. [label] is null when the category needs no split. */
data class ToolSection(@param:StringRes val label: Int?, val tools: List<Tool>)

/** Open-data tools grouped by subject, so a country's list can be filtered. */
data class DataTopic(@param:StringRes val label: Int, val tools: List<Tool>, val isCatalogue: Boolean = false)

/**
 * Every tool in the app, in display order. This is the single source for the home screen,
 * search, recents and pins: add a tool here and to [NavGraph] and it shows up everywhere.
 */
object ToolRegistry {
    val network = listOf(
        ToolSection(R.string.section_tests, listOf(
            Tool(Screen.PingTest, R.string.ping_test_title, R.string.ping_test_desc, Icons.Filled.NetworkPing),
            Tool(Screen.ContinuousPing, R.string.continuous_ping_title, R.string.continuous_ping_desc, Icons.Filled.Timeline),
            Tool(Screen.SpeedTest, R.string.speed_test_title, R.string.speed_test_desc, Icons.Filled.Speed),
            Tool(Screen.Traceroute, R.string.traceroute_title, R.string.traceroute_desc, Icons.AutoMirrored.Filled.AltRoute),
            Tool(Screen.DnsBenchmark, R.string.dns_benchmark_title, R.string.dns_benchmark_desc, Icons.Filled.Leaderboard),
            Tool(Screen.CdnLatencyTest, R.string.cdn_latency_title, R.string.cdn_latency_desc, Icons.Filled.Cloud),
        )),
        ToolSection(R.string.section_local_network, listOf(
            Tool(Screen.NetworkScan, R.string.network_scan_title, R.string.network_scan_desc, Icons.Filled.Radar),
            Tool(Screen.WifiAnalyzer, R.string.wifi_analyzer_title, R.string.wifi_analyzer_desc, Icons.Filled.Wifi),
            Tool(Screen.PortScan, R.string.port_scan_title, R.string.port_scan_desc, Icons.Filled.SettingsEthernet),
            Tool(Screen.SubnetCalculator, R.string.subnet_calc_title, R.string.subnet_calc_desc, Icons.Filled.Calculate),
            Tool(Screen.IPCalculator, R.string.ip_calc_title, R.string.ip_calc_desc, Icons.Filled.Lan),
        )),
        ToolSection(R.string.section_lookup, listOf(
            Tool(Screen.IpLookup, R.string.ip_lookup_title, R.string.ip_lookup_desc, Icons.Filled.TravelExplore),
            Tool(Screen.DnsLookup, R.string.dns_lookup_title, R.string.dns_lookup_desc, Icons.Filled.Dns),
            Tool(Screen.WhoisLookup, R.string.whois_lookup_title, R.string.whois_lookup_desc, Icons.Filled.Badge),
            Tool(Screen.SSLChecker, R.string.ssl_checker_title, R.string.ssl_checker_desc, Icons.Filled.Lock),
        )),
    )

    val device = listOf(
        ToolSection(R.string.section_this_device, listOf(
            Tool(Screen.DeviceInfo, R.string.device_info_title, R.string.device_info_desc, Icons.Filled.Phone),
            Tool(Screen.BatteryInfo, R.string.battery_info_title, R.string.battery_info_desc, Icons.Filled.BatteryFull),
            Tool(Screen.StorageAnalyzer, R.string.storage_analyzer_title, R.string.storage_analyzer_desc, Icons.Filled.Storage),
            Tool(Screen.DisplayInfo, R.string.display_info_title, R.string.display_info_desc, Icons.Filled.Fullscreen),
            Tool(Screen.CameraInfo, R.string.camera_info_title, R.string.camera_info_desc, Icons.Filled.PhotoCamera),
            Tool(Screen.DrmInfo, R.string.drm_info_title, R.string.drm_info_desc, Icons.Filled.Copyright),
            Tool(Screen.SecurityAudit, R.string.security_audit_title, R.string.security_audit_desc, Icons.Filled.VerifiedUser),
        )),
        ToolSection(R.string.section_sensors, listOf(
            Tool(Screen.SensorDashboard, R.string.sensor_dashboard_title, R.string.sensor_dashboard_desc, Icons.Filled.Sensors),
            Tool(Screen.GpsLocation, R.string.gps_location_title, R.string.gps_location_desc, Icons.Filled.MyLocation),
            Tool(Screen.BluetoothScanner, R.string.bluetooth_scanner_title, R.string.bluetooth_scanner_desc, Icons.Filled.Bluetooth),
            Tool(Screen.NfcReader, R.string.nfc_reader_title, R.string.nfc_reader_desc, Icons.Filled.Nfc),
        )),
    )

    val encoder = listOf(ToolSection(null, listOf(
        Tool(Screen.JsonFormatter, R.string.json_formatter_title, R.string.json_formatter_desc, Icons.Filled.DataObject),
        Tool(Screen.Base64Tool, R.string.base64_title, R.string.base64_desc, Icons.Filled.Code),
        Tool(Screen.UrlEncoder, R.string.url_encoder_title, R.string.url_encoder_desc, Icons.Filled.Link),
        Tool(Screen.BinaryConverter, R.string.binary_converter_title, R.string.binary_converter_desc, Icons.Filled.Pin),
        Tool(Screen.HexEncoder, R.string.hex_encoder_title, R.string.hex_encoder_desc, Icons.Filled.Memory),
        Tool(Screen.AsciiConverter, R.string.ascii_converter_title, R.string.ascii_converter_desc, Icons.Filled.TextFields),
        Tool(Screen.JwtDecoder, R.string.jwt_decoder_title, R.string.jwt_decoder_desc, Icons.Filled.Token),
        Tool(Screen.ImageBase64, R.string.image_base64_title, R.string.image_base64_desc, Icons.Filled.Image),
    )))

    val security = listOf(ToolSection(null, listOf(
        Tool(Screen.HashGenerator, R.string.hash_generator_title, R.string.hash_generator_desc, Icons.Filled.Tag),
        Tool(Screen.CaesarCipher, R.string.caesar_cipher_title, R.string.caesar_cipher_desc, Icons.Filled.Key),
        Tool(Screen.MorseCode, R.string.morse_code_title, R.string.morse_code_desc, Icons.Filled.GraphicEq),
        Tool(Screen.PasswordGenerator, R.string.password_generator_title, R.string.password_generator_desc, Icons.Filled.Password),
        Tool(Screen.PasswordStrengthChecker, R.string.password_strength_checker_title, R.string.password_strength_checker_desc, Icons.Filled.Shield),
        Tool(Screen.FileHash, R.string.file_hash_title, R.string.file_hash_desc, Icons.Filled.Fingerprint),
    )))

    val qr = listOf(ToolSection(null, listOf(
        Tool(Screen.QrGenerator, R.string.qr_generator_title, R.string.qr_generator_desc, Icons.Filled.QrCode2),
        Tool(Screen.BarcodeGenerator, R.string.barcode_generator_title, R.string.barcode_generator_desc, Icons.Filled.ViewWeek),
        Tool(Screen.QrScanner, R.string.qr_scanner_title, R.string.qr_scanner_desc, Icons.Filled.QrCodeScanner),
    )))

    val web = listOf(
        ToolSection(R.string.section_requests, listOf(
            Tool(Screen.ApiTester, R.string.api_tester_title, R.string.api_tester_desc, Icons.Filled.Api),
            Tool(Screen.CustomRequest, R.string.custom_request_title, R.string.custom_request_desc, Icons.AutoMirrored.Filled.Send),
            Tool(Screen.HttpHeaders, R.string.http_headers_title, R.string.http_headers_desc, Icons.Filled.Http),
        )),
        ToolSection(R.string.section_websites, listOf(
            Tool(Screen.RobotsTxt, R.string.robots_txt_title, R.string.robots_txt_desc, Icons.Filled.SmartToy),
            Tool(Screen.SitemapViewer, R.string.sitemap_viewer_title, R.string.sitemap_viewer_desc, Icons.Filled.Map),
            Tool(Screen.UserAgentParser, R.string.user_agent_parser_title, R.string.user_agent_parser_desc, Icons.Filled.Web),
        )),
    )

    val pdf = listOf(
        ToolSection(R.string.section_read_organise, listOf(
            Tool(Screen.PdfViewer, R.string.pdf_viewer_title, R.string.pdf_viewer_desc, Icons.Filled.PictureAsPdf),
            Tool(Screen.PdfMerge, R.string.pdf_merge_title, R.string.pdf_merge_desc, Icons.AutoMirrored.Filled.MergeType),
            Tool(Screen.PdfSplit, R.string.pdf_split_title, R.string.pdf_split_desc, Icons.AutoMirrored.Filled.CallSplit),
            Tool(Screen.CompressPdf, R.string.compress_pdf_title, R.string.compress_pdf_desc, Icons.Filled.Compress),
            Tool(Screen.PdfPassword, R.string.pdf_password_title, R.string.pdf_password_desc, Icons.Filled.Lock),
        )),
        ToolSection(R.string.section_convert, listOf(
            Tool(Screen.ImageToPdf, R.string.image_to_pdf_title, R.string.image_to_pdf_desc, Icons.Filled.PhotoLibrary),
            Tool(Screen.SlidesToPdf, R.string.slides_to_pdf_title, R.string.slides_to_pdf_desc, Icons.Filled.Slideshow),
            Tool(Screen.PdfToImage, R.string.pdf_to_image_title, R.string.pdf_to_image_desc, Icons.Filled.BurstMode),
        )),
    )

    val editor = listOf(ToolSection(null, listOf(
        Tool(Screen.TextEditor, R.string.text_editor_title, R.string.text_editor_desc, Icons.Filled.EditNote),
        Tool(Screen.MarkdownEditor, R.string.markdown_editor_title, R.string.markdown_editor_desc, Icons.Filled.Description),
        Tool(Screen.MarkdownPreview, R.string.markdown_preview_title, R.string.markdown_preview_desc, Icons.AutoMirrored.Filled.Article),
        Tool(Screen.SvgViewer, R.string.svg_viewer_title, R.string.svg_viewer_desc, Icons.Filled.Draw),
    )))

    val media = listOf(
        ToolSection(R.string.section_edit, listOf(
            Tool(Screen.ImageCropper, R.string.image_cropper_title, R.string.image_cropper_desc, Icons.Filled.Crop),
            Tool(Screen.ImageRotateFlip, R.string.image_rotate_flip_title, R.string.image_rotate_flip_desc, Icons.AutoMirrored.Filled.RotateRight),
            Tool(Screen.ImageFilters, R.string.image_filters_title, R.string.image_filters_desc, Icons.Filled.FilterVintage),
            Tool(Screen.ImageWatermark, R.string.image_watermark_title, R.string.image_watermark_desc, Icons.Filled.BrandingWatermark),
            Tool(Screen.ImageBackgroundRemover, R.string.image_bg_remover_title, R.string.image_bg_remover_desc, Icons.Filled.AutoFixHigh),
        )),
        ToolSection(R.string.section_resize, listOf(
            Tool(Screen.CompressImage, R.string.compress_image_title, R.string.compress_image_desc, Icons.Filled.PhotoSizeSelectLarge),
            Tool(Screen.ImageResizer, R.string.image_resizer_title, R.string.image_resizer_desc, Icons.Filled.AspectRatio),
            Tool(Screen.ImageFormatConverter, R.string.image_format_converter_title, R.string.image_format_converter_desc, Icons.Filled.SwapHoriz),
            Tool(Screen.FaviconGenerator, R.string.favicon_generator_title, R.string.favicon_generator_desc, Icons.Filled.Star),
        )),
        ToolSection(R.string.section_create, listOf(
            Tool(Screen.PhotoCollage, R.string.photo_collage_title, R.string.photo_collage_desc, Icons.Filled.GridView),
            Tool(Screen.MemeGenerator, R.string.meme_generator_title, R.string.meme_generator_desc, Icons.Filled.EmojiEmotions),
            Tool(Screen.GifMaker, R.string.gif_maker_title, R.string.gif_maker_desc, Icons.Filled.Gif),
            Tool(Screen.ScreenshotStitcher, R.string.screenshot_stitcher_title, R.string.screenshot_stitcher_desc, Icons.Filled.ViewDay),
        )),
        ToolSection(R.string.section_photo_info, listOf(
            Tool(Screen.ExifViewer, R.string.exif_viewer_title, R.string.exif_viewer_desc, Icons.Filled.ImageSearch),
            Tool(Screen.ExifRemover, R.string.exif_remover_title, R.string.exif_remover_desc, Icons.Filled.CleaningServices),
        )),
        ToolSection(R.string.section_colour, listOf(
            Tool(Screen.ColorPicker, R.string.color_picker_title, R.string.color_picker_desc, Icons.Filled.Colorize),
            Tool(Screen.ColorConverter, R.string.color_converter_title, R.string.color_converter_desc, Icons.Filled.InvertColors),
            Tool(Screen.ColorPalette, R.string.color_palette_title, R.string.color_palette_desc, Icons.Filled.ColorLens),
        )),
    )

    val converter = listOf(
        ToolSection(R.string.section_everyday, listOf(
            Tool(Screen.UnitConverter, R.string.unit_converter_title, R.string.unit_converter_desc, Icons.Filled.Straighten),
            Tool(Screen.CurrencyConverter, R.string.currency_converter_title, R.string.currency_converter_desc, Icons.Filled.CurrencyExchange),
            Tool(Screen.DateCalculator, R.string.date_calculator_title, R.string.date_calculator_desc, Icons.Filled.DateRange),
            Tool(Screen.WorldTime, R.string.world_time_title, R.string.world_time_desc, Icons.Filled.Public),
            Tool(Screen.ScientificCalculator, R.string.scientific_calc_title, R.string.scientific_calc_desc, Icons.Filled.Calculate),
        )),
        ToolSection(R.string.section_technical, listOf(
            Tool(Screen.UnixTimestamp, R.string.unix_timestamp_title, R.string.unix_timestamp_desc, Icons.Filled.Schedule),
            Tool(Screen.NumberBaseConverter, R.string.number_base_converter_title, R.string.number_base_converter_desc, Icons.Filled.Tag),
            Tool(Screen.UuidGenerator, R.string.uuid_generator_title, R.string.uuid_generator_desc, Icons.Filled.VpnKey),
            Tool(Screen.AspectRatioCalculator, R.string.aspect_ratio_calc_title, R.string.aspect_ratio_calc_desc, Icons.Filled.AspectRatio),
        )),
    )

    val text = listOf(
        ToolSection(R.string.section_text, listOf(
            Tool(Screen.TextCounter, R.string.text_counter_title, R.string.text_counter_desc, Icons.Filled.Numbers),
            Tool(Screen.TextCaseConverter, R.string.text_case_converter_title, R.string.text_case_converter_desc, Icons.Filled.TextFormat),
            Tool(Screen.TextDiff, R.string.text_diff_title, R.string.text_diff_desc, Icons.Filled.Compare),
            Tool(Screen.LoremIpsum, R.string.lorem_ipsum_title, R.string.lorem_ipsum_desc, Icons.AutoMirrored.Filled.Notes),
            Tool(Screen.TypingTest, R.string.typing_test_title, R.string.typing_test_desc, Icons.Filled.Keyboard),
        )),
        ToolSection(R.string.section_time, listOf(
            Tool(Screen.NotePad, R.string.note_pad_title, R.string.note_pad_desc, Icons.Filled.NoteAlt),
            Tool(Screen.PomodoroTimer, R.string.pomodoro_timer_title, R.string.pomodoro_timer_desc, Icons.Filled.AvTimer),
            Tool(Screen.Stopwatch, R.string.stopwatch_title, R.string.stopwatch_desc, Icons.Filled.Timer),
            Tool(Screen.RandomGenerator, R.string.random_generator_title, R.string.random_generator_desc, Icons.Filled.Casino),
        )),
    )

    val malaysia = listOf(
        DataTopic(R.string.topic_population, listOf(
            Tool(Screen.Population, R.string.population_title, R.string.population_desc, Icons.Filled.People),
            Tool(Screen.BirthsDeaths, R.string.births_deaths_title, R.string.births_deaths_desc, Icons.Filled.ChildCare),
            Tool(Screen.BirthdayExplorer, R.string.birthday_explorer_title, R.string.birthday_explorer_desc, Icons.Filled.Cake),
            Tool(Screen.Marriage, R.string.marriage_title, R.string.marriage_desc, Icons.Filled.Favorite),
            Tool(Screen.Immigration, R.string.immigration_title, R.string.immigration_desc, Icons.Filled.Flight),
        )),
        DataTopic(R.string.topic_economy, listOf(
            Tool(Screen.Gdp, R.string.gdp_title, R.string.gdp_desc, Icons.Filled.BarChart),
            Tool(Screen.FuelPrice, R.string.fuel_price_title, R.string.fuel_price_desc, Icons.Filled.LocalGasStation),
            Tool(Screen.CpiInflation, R.string.cpi_inflation_title, R.string.cpi_inflation_desc, Icons.Filled.StackedLineChart),
            Tool(Screen.ExchangeRate, R.string.exchange_rate_title, R.string.exchange_rate_desc, Icons.Filled.Paid),
            Tool(Screen.HouseholdIncome, R.string.household_income_title, R.string.household_income_desc, Icons.Filled.AccountBalance),
            Tool(Screen.LabourMarket, R.string.labour_market_title, R.string.labour_market_desc, Icons.Filled.Work),
            Tool(Screen.EpfDividend, R.string.epf_dividend_title, R.string.epf_dividend_desc, Icons.Filled.Savings),
            Tool(Screen.InterestRate, R.string.interest_rate_title, R.string.interest_rate_desc, Icons.Filled.Percent),
        )),
        DataTopic(R.string.topic_transport, listOf(
            Tool(Screen.TransitRealtime, R.string.transit_realtime_title, R.string.transit_realtime_desc, Icons.Filled.DirectionsBus),
            Tool(Screen.TransportRidership, R.string.transport_ridership_title, R.string.transport_ridership_desc, Icons.Filled.Train),
            Tool(Screen.VehicleRegistration, R.string.vehicle_registration_title, R.string.vehicle_registration_desc, Icons.Filled.DirectionsCar),
        )),
        DataTopic(R.string.topic_health, listOf(
            Tool(Screen.Covid, R.string.covid_title, R.string.covid_desc, Icons.Filled.Coronavirus),
            Tool(Screen.BloodDonation, R.string.blood_donation_title, R.string.blood_donation_desc, Icons.Filled.Bloodtype),
        )),
        DataTopic(R.string.topic_environment, listOf(
            Tool(Screen.Electricity, R.string.electricity_title, R.string.electricity_desc, Icons.Filled.ElectricBolt),
            Tool(Screen.Weather, R.string.weather_title, R.string.weather_desc, Icons.Filled.Cloud),
        )),
        DataTopic(R.string.topic_safety, listOf(
            Tool(Screen.Crime, R.string.crime_title, R.string.crime_desc, Icons.Filled.Policy),
        )),
        DataTopic(R.string.topic_catalogues, listOf(
            Tool(Screen.DataCatalogue, R.string.data_catalogue_title, R.string.data_catalogue_desc, Icons.Filled.Dataset),
            Tool(Screen.SwkDataCatalogue, R.string.swk_data_catalogue_title, R.string.swk_data_catalogue_desc, Icons.Filled.Dataset),
        ), isCatalogue = true),
    )

    val singapore = listOf(
        DataTopic(R.string.topic_weather, listOf(
            Tool(Screen.SgWeather, R.string.sg_weather_title, R.string.sg_weather_desc, Icons.Filled.Cloud),
            Tool(Screen.SgAirQuality, R.string.sg_air_quality_title, R.string.sg_air_quality_desc, Icons.Filled.Air),
            Tool(Screen.SgEnvironment, R.string.sg_environment_title, R.string.sg_environment_desc, Icons.Filled.Thermostat),
            Tool(Screen.SgWbgt, R.string.sg_wbgt_title, R.string.sg_wbgt_desc, Icons.Filled.Whatshot),
            Tool(Screen.SgLightning, R.string.sg_lightning_title, R.string.sg_lightning_desc, Icons.Filled.FlashOn),
            Tool(Screen.SgFloodAlert, R.string.sg_flood_alert_title, R.string.sg_flood_alert_desc, Icons.Filled.Flood),
        )),
        DataTopic(R.string.topic_transport, listOf(
            Tool(Screen.SgTaxi, R.string.sg_taxi_title, R.string.sg_taxi_desc, Icons.Filled.LocalTaxi),
            Tool(Screen.SgCarpark, R.string.sg_carpark_title, R.string.sg_carpark_desc, Icons.Filled.LocalParking),
            Tool(Screen.SgTraffic, R.string.sg_traffic_title, R.string.sg_traffic_desc, Icons.Filled.Videocam),
        )),
        DataTopic(R.string.topic_ip, listOf(
            Tool(Screen.SgDesignPatent, R.string.sg_design_patent_title, R.string.sg_design_patent_desc, Icons.Filled.DesignServices),
        )),
        DataTopic(R.string.topic_catalogues, listOf(
            Tool(Screen.SgDataCatalogue, R.string.sg_data_catalogue_title, R.string.sg_data_catalogue_desc, Icons.Filled.Dataset),
        ), isCatalogue = true),
    )

    val ireland = listOf(
        DataTopic(R.string.topic_catalogues, listOf(
            Tool(Screen.IeDataCatalogue, R.string.ie_data_catalogue_title, R.string.ie_data_catalogue_desc, Icons.Filled.Dataset),
        ), isCatalogue = true),
    )

    val categories: List<ToolCategory> get() = ToolCategory.entries

    val countries: List<DataCountry> get() = DataCountry.entries

    /** All tools, unique by route. */
    val all: List<Tool> by lazy {
        categories.flatMap { it.tools } + countries.flatMap { it.tools }
    }

    private val byRoute: Map<String, Tool> by lazy { all.associateBy { it.route } }

    fun find(route: String): Tool? = byRoute[route]

    /** Accent for a tool's icon: its category colour, or the open-data colour. */
    fun accent(tool: Tool): ToolAccent =
        categories.firstOrNull { tool in it.tools }?.accent ?: ToolAccent.Data
}

/** Icon colours, one per category, with a lighter step for dark surfaces. */
enum class ToolAccent(val light: Color, val dark: Color) {
    Violet(Color(0xFF6A45E0), Color(0xFFB9A8FF)),
    Blue(Color(0xFF1D64D8), Color(0xFF7DB2FF)),
    Teal(Color(0xFF00806A), Color(0xFF4FD8BE)),
    Orange(Color(0xFFC2510C), Color(0xFFFFA366)),
    Pink(Color(0xFFC02672), Color(0xFFFF8FC0)),
    Gold(Color(0xFF8A6100), Color(0xFFFFD166)),
    Red(Color(0xFFC81E1E), Color(0xFFFF8A80)),
    Green(Color(0xFF15803D), Color(0xFF63D98B)),
    Data(Color(0xFF0E7490), Color(0xFF67D4EC)),
}

enum class ToolCategory(
    @param:StringRes val label: Int,
    val icon: ImageVector,
    val accent: ToolAccent,
    val sections: List<ToolSection>,
) {
    NETWORK(R.string.category_network, Icons.Filled.Wifi, ToolAccent.Blue, ToolRegistry.network),
    DEVICE(R.string.category_device, Icons.Filled.PhoneAndroid, ToolAccent.Teal, ToolRegistry.device),
    PDF(R.string.category_pdf, Icons.Filled.PictureAsPdf, ToolAccent.Red, ToolRegistry.pdf),
    MEDIA(R.string.category_media, Icons.Filled.Image, ToolAccent.Pink, ToolRegistry.media),
    CONVERTERS(R.string.category_converters, Icons.Filled.Calculate, ToolAccent.Orange, ToolRegistry.converter),
    TEXT(R.string.category_text, Icons.Filled.TextFields, ToolAccent.Gold, ToolRegistry.text),
    ENCODERS(R.string.category_encoders, Icons.Filled.Code, ToolAccent.Violet, ToolRegistry.encoder),
    SECURITY(R.string.category_security, Icons.Filled.Shield, ToolAccent.Green, ToolRegistry.security),
    WEB(R.string.category_web, Icons.Filled.Language, ToolAccent.Blue, ToolRegistry.web),
    EDITORS(R.string.category_editors, Icons.Filled.EditNote, ToolAccent.Violet, ToolRegistry.editor),
    QR(R.string.category_qr, Icons.Filled.QrCode2, ToolAccent.Teal, ToolRegistry.qr);

    val tools: List<Tool> = sections.flatMap { it.tools }
}

enum class DataCountry(
    @param:StringRes val label: Int,
    val source: String,
    @param:DrawableRes val flag: Int,
    val topics: List<DataTopic>,
) {
    MALAYSIA(R.string.country_malaysia, "data.gov.my", R.drawable.flag_my, ToolRegistry.malaysia),
    SINGAPORE(R.string.country_singapore, "data.gov.sg", R.drawable.flag_sg, ToolRegistry.singapore),
    IRELAND(R.string.country_ireland, "data.gov.ie", R.drawable.flag_ie, ToolRegistry.ireland);

    val tools: List<Tool> = topics.flatMap { it.tools }
}
