package cv.toolkit.data

enum class ClientKind(val label: String) {
    COMPUTER("Computer"),
    PHONE("Phone"),
    TABLET("Tablet"),
    TV("TV"),
    CONSOLE("Game console"),
    BOT("Bot"),
    TOOL("Developer tool"),
    UNKNOWN("Unknown device"),
}

data class UserAgent(
    val kind: ClientKind,
    val name: String?,
    val version: String?,
    val engine: String?,
    val engineVersion: String?,
    val system: String?,
    val systemVersion: String?,
    val device: String?,
    /** What the text leaves out or states on purpose for compatibility. */
    val note: String?,
) {
    val isMobile: Boolean get() = kind == ClientKind.PHONE || kind == ClientKind.TABLET
}

/** Token to name. Nearly every browser also claims to be Chrome and Safari, so the specific ones come first. */
private val browsers = listOf(
    "EdgA/" to "Microsoft Edge", "EdgiOS/" to "Microsoft Edge", "Edg/" to "Microsoft Edge", "Edge/" to "Microsoft Edge",
    "OPR/" to "Opera", "OPT/" to "Opera", "OPiOS/" to "Opera", "Opera Mini/" to "Opera Mini",
    "SamsungBrowser/" to "Samsung Internet", "UCBrowser/" to "UC Browser", "UBrowser/" to "UC Browser", "Vivaldi/" to "Vivaldi", "YaBrowser/" to "Yandex Browser",
    "Brave/" to "Brave", "DuckDuckGo/" to "DuckDuckGo", "Ddg/" to "DuckDuckGo", "HuaweiBrowser/" to "Huawei Browser", "MiuiBrowser/" to "Mi Browser",
    "Whale/" to "Naver Whale", "QQBrowser/" to "QQ Browser", "Silk/" to "Amazon Silk", "MicroMessenger/" to "WeChat", "Instagram " to "Instagram",
    "FBAV/" to "Facebook", "GSA/" to "Google app", "SeaMonkey/" to "SeaMonkey", "FxiOS/" to "Firefox", "Focus/" to "Firefox Focus", "Firefox/" to "Firefox",
    "CriOS/" to "Chrome", "HeadlessChrome/" to "Chrome without a window", "Chromium/" to "Chromium",
)

private val tools = listOf(
    "curl/" to "curl", "Wget/" to "Wget", "PostmanRuntime/" to "Postman", "insomnia/" to "Insomnia", "HTTPie/" to "HTTPie", "python-requests/" to "Python Requests",
    "Python-urllib/" to "Python urllib", "aiohttp/" to "Python aiohttp", "okhttp/" to "OkHttp", "Go-http-client/" to "Go", "axios/" to "Axios",
    "node-fetch/" to "Node fetch", "Apache-HttpClient/" to "Apache HttpClient", "libwww-perl/" to "Perl libwww", "Dalvik/" to "Android app", "CVToolkit/" to "CV Toolkit",
    "Java/" to "Java", "CFNetwork/" to "Apple app",
)

private val knownBots = listOf("Slurp" to "Yahoo Slurp", "facebookexternalhit" to "Facebook link preview", "Mediapartners-Google" to "Google AdSense", "WhatsApp" to "WhatsApp link preview")

// CUBOT is a phone brand.
private val botWord = Regex("(?<![\\w-])((?!cubot)[\\w.-]*(?:bot|crawler|spider)[\\w-]*)(?:/([\\d.]+))?", RegexOption.IGNORE_CASE)

private val windowsVersions = mapOf("10.0" to "10 or 11", "6.3" to "8.1", "6.2" to "8", "6.1" to "7", "6.0" to "Vista", "5.2" to "XP", "5.1" to "XP", "5.0" to "2000")

fun parseUserAgent(text: String): UserAgent {
    val agent = text.trim()
    fun has(token: String) = agent.contains(token)
    fun after(token: String): String? = agent.substringAfter(token, "").takeWhile { it !in " ;),[" }.takeIf { it.isNotEmpty() }
    fun number(pattern: String): String? = Regex(pattern).find(agent)?.groupValues?.get(1)?.replace('_', '.')

    val isApple = has("iPhone") || has("iPad") || has("iPod")
    val isAndroid = has("Android")

    val (system, systemVersion) = when {
        has("Windows Phone") -> "Windows Phone" to number("Windows Phone (?:OS )?([\\d.]+)")
        has("Windows NT") -> "Windows" to number("Windows NT ([\\d.]+)")?.let { windowsVersions[it] ?: "NT $it" }
        isApple -> (if (has("iPad")) "iPadOS" else "iOS") to number("OS (\\d+(?:[._]\\d+)*) like Mac")
        has("AppleTV") -> "tvOS" to null
        isAndroid -> "Android" to number("Android (\\d+(?:\\.\\d+)*)")
        has("HarmonyOS") -> "HarmonyOS" to null
        has("CrOS") -> "ChromeOS" to null
        has("Mac OS X") || has("Macintosh") -> "macOS" to number("Mac OS X (\\d+(?:[._]\\d+)*)")
        has("Tizen") -> "Tizen" to number("Tizen ([\\d.]+)")
        has("Web0S") || has("webOS") -> "webOS" to null
        has("PlayStation") -> "PlayStation" to number("PlayStation (?:Vita )?([\\d.]+)")
        has("Nintendo") -> "Nintendo" to null
        has("Ubuntu") -> "Ubuntu" to null
        has("Fedora") -> "Fedora" to null
        has("Debian") -> "Debian" to null
        has("Linux") || has("X11") -> "Linux" to null
        else -> null to null
    }

    val knownBot = knownBots.firstOrNull { has(it.first) }
    val bot = knownBot?.let { it.second to after(it.first + "/") }
        ?: botWord.find(agent)?.let { it.groupValues[1] to it.groupValues[2].takeIf(String::isNotEmpty) }
    val tool = tools.firstOrNull { agent.startsWith(it.first, ignoreCase = true) || (it.first == "CFNetwork/" && has(it.first)) }
    val browser: Pair<String?, String?> = browsers.firstOrNull { has(it.first) }?.let { it.second to after(it.first) } ?: when {
        has("Opera/") -> "Opera" to (after("Version/") ?: after("Opera/"))
        has("MSIE ") -> "Internet Explorer" to after("MSIE ")
        has("Trident/") -> "Internet Explorer" to after("rv:")
        has("Chrome/") -> (if (has("; wv)")) "Android WebView" else "Chrome") to after("Chrome/")
        isAndroid && has("Version/") -> "Android Browser" to after("Version/")
        has("Safari/") -> "Safari" to after("Version/")
        isApple && has("AppleWebKit/") -> "App with a web view" to null
        else -> null to null
    }

    val chromium = after("Chrome/") ?: after("Chromium/") ?: after("HeadlessChrome/")
    val (engine, engineVersion) = when {
        has("Edge/") -> "EdgeHTML" to after("Edge/")
        // Apple allows only its own engine, whatever the browser is called.
        isApple && has("AppleWebKit/") -> "WebKit" to after("AppleWebKit/")
        chromium != null -> "Blink" to chromium
        has("AppleWebKit/") -> "WebKit" to after("AppleWebKit/")
        has("Trident/") -> "Trident" to after("Trident/")
        has("Presto/") -> "Presto" to after("Presto/")
        has("Gecko/") -> "Gecko" to after("rv:")
        else -> null to null
    }

    val model = if (isAndroid) androidModel(agent) else null
    val kind = when {
        bot != null -> ClientKind.BOT
        tool != null -> ClientKind.TOOL
        Regex("smart-?tv|android tv|google ?tv|appletv|hbbtv|bravia|web0s|crkey|\\baft[a-z]{1,2}\\b", RegexOption.IGNORE_CASE).containsMatchIn(agent) -> ClientKind.TV
        has("PlayStation") || has("Xbox") || has("Nintendo") -> ClientKind.CONSOLE
        has("iPad") || has("Tablet") || (isAndroid && !has("Mobile")) -> ClientKind.TABLET
        isApple || isAndroid || has("Mobile") || has("Windows Phone") -> ClientKind.PHONE
        system != null -> ClientKind.COMPUTER
        else -> ClientKind.UNKNOWN
    }
    return UserAgent(
        kind = kind,
        name = bot?.first ?: tool?.second ?: browser.first,
        version = if (bot != null) bot.second else if (tool != null) after(tool.first) ?: number("/([\\d.]+)") else browser.second,
        engine = engine,
        engineVersion = engineVersion,
        system = system,
        systemVersion = systemVersion,
        device = when {
            has("iPhone") -> "iPhone"
            has("iPad") -> "iPad"
            has("iPod") -> "iPod touch"
            has("Macintosh") -> "Mac"
            has("Xbox") -> "Xbox"
            else -> model
        },
        note = when {
            bot != null && browser.first != null && isAndroid -> "Bots often describe themselves as a phone to see the mobile page."
            isAndroid && Regex("; K\\)|; K;").containsMatchIn(agent) -> "Chrome hides the real model and always says Android 10."
            system == "macOS" && systemVersion == "10.15.7" -> "Browsers stopped counting at 10.15.7, so it may be newer. iPads also say they are a Mac."
            else -> null
        },
    )
}

/** "Linux; Android 14; SM-S918B Build/UP1A; wv" → "Samsung SM-S918B". */
private fun androidModel(agent: String): String? {
    val details = agent.substringAfter('(', "").substringBefore(')').split(';').map { it.trim() }
    val model = details.drop(details.indexOfFirst { it.startsWith("Android") } + 1)
        .map { it.substringBefore(" Build/").trim() }
        .firstOrNull { it.length > 1 && it != "wv" && !it.startsWith("Build/") && !it.startsWith("rv:") && !Regex("[a-z]{2}-[A-Za-z]{2}|Mobile|Tablet").matches(it) }
        ?: return null
    return when {
        model.startsWith("SM-") || model.startsWith("GT-") -> "Samsung $model"
        model.startsWith("SAMSUNG ") -> "Samsung " + model.removePrefix("SAMSUNG ")
        model.startsWith("Pixel") || model.startsWith("Nexus") -> "Google $model"
        else -> model
    }
}
