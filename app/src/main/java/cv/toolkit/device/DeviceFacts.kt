package cv.toolkit.device

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import cv.toolkit.screens.formatByteSize
import java.io.File
import java.util.Locale
import java.util.TimeZone

const val ANDROID_ID_LABEL = "Android ID"

/** Everything the phone tells an app about itself. Slow: it reads files and starts the graphics driver. */
fun readDeviceFacts(context: Context): List<FactGroup> = listOf(
    deviceFacts(context),
    processorFacts(),
    memoryFacts(context),
    screenFacts(context),
    batteryFacts(context),
    connectivityFacts(context),
    systemFacts(context),
)

/** "Google Pixel 9", without naming the maker twice. */
fun deviceName(manufacturer: String = Build.MANUFACTURER, model: String = Build.MODEL): String {
    val maker = manufacturer.replaceFirstChar { it.titlecase(Locale.ROOT) }
    return if (model.startsWith(manufacturer, ignoreCase = true)) model.replaceFirstChar { it.titlecase(Locale.ROOT) } else "$maker $model".trim()
}

private fun known(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() && it != Build.UNKNOWN }

@SuppressLint("HardwareIds", "MissingPermission")
private fun deviceFacts(context: Context): FactGroup {
    val phone = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    val features = context.packageManager
    val type = when {
        features.hasSystemFeature(PackageManager.FEATURE_LEANBACK) -> "TV"
        features.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) -> "Car"
        features.hasSystemFeature(PackageManager.FEATURE_WATCH) -> "Watch"
        context.resources.configuration.smallestScreenWidthDp >= 600 -> "Tablet"
        else -> "Phone"
    }
    return FactGroup(
        "Device",
        listOf(
            "Name" to deviceName(),
            "Model" to known(Build.MODEL),
            "Manufacturer" to known(Build.MANUFACTURER),
            "Brand" to known(Build.BRAND),
            "Type" to type,
            "Code name" to known(Build.DEVICE),
            "Board" to known(Build.BOARD),
            "Hardware" to known(Build.HARDWARE),
            ANDROID_ID_LABEL to readOrNull { Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) },
            "Build fingerprint" to known(Build.FINGERPRINT),
            "eSIM support" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) yesNo(features.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)) else null,
            // Needs a permission on most Android versions, without it the row is left out.
            "Mobile network" to readOrNull { phone?.dataNetworkType }?.let(::networkTypeName),
            "Network operator" to known(readOrNull { phone?.networkOperatorName }),
            "SIM operator" to known(readOrNull { phone?.simOperatorName }),
        ),
    )
}

@Suppress("DEPRECATION")
private fun networkTypeName(type: Int): String? = when (type) {
    TelephonyManager.NETWORK_TYPE_NR -> "5G"
    TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
    TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSDPA,
    TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_UMTS,
    -> "3G"
    TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_GSM -> "2G"
    else -> null
}

private fun processorFacts(): FactGroup {
    val cpu = readOrNull { cpuInfo(File("/proc/cpuinfo").readText()) }.orEmpty()
    val gpu = readGpu()
    return FactGroup(
        "Processor",
        listOf(
            "Chip" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) known(listOfNotNull(known(Build.SOC_MANUFACTURER), known(Build.SOC_MODEL)).joinToString(" ")) else null,
            "Processor" to (cpu["Processor"] ?: cpu["model name"] ?: known(Build.HARDWARE)),
            "Hardware" to (cpu["Hardware"] ?: known(Build.HARDWARE)),
            "Architecture" to System.getProperty("os.arch"),
            "Preferred ABI" to Build.SUPPORTED_ABIS.firstOrNull(),
            "Supported ABIs" to Build.SUPPORTED_ABIS.joinToString(", "),
            "Cores" to Runtime.getRuntime().availableProcessors().toString(),
            "Clock speed" to clockSpeed(),
            "Governor" to kernelValue("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor"),
            "Graphics chip" to gpu?.renderer,
            "Graphics maker" to gpu?.vendor,
            "Graphics driver" to gpu?.version,
        ),
    )
}

/** Slow and fast cores have their own ranges, so this looks at all of them. */
private fun clockSpeed(): String? {
    val cores = 0 until Runtime.getRuntime().availableProcessors()
    fun kilohertz(name: String) = cores.mapNotNull { kernelValue("/sys/devices/system/cpu/cpu$it/cpufreq/$name")?.toLongOrNull() }
    val low = kilohertz("cpuinfo_min_freq").minOrNull() ?: return null
    val high = kilohertz("cpuinfo_max_freq").maxOrNull() ?: return null
    return "${low / 1000} to ${high / 1000} MHz"
}

internal fun cpuInfo(text: String): Map<String, String> =
    text.lineSequence().filter { ':' in it }.associate { it.substringBefore(':').trim() to it.substringAfter(':').trim() }.filterValues { it.isNotEmpty() }

private class Gpu(val renderer: String?, val vendor: String?, val version: String?)

/** The graphics driver only answers inside a context, so this makes one with a surface of one pixel. */
private fun readGpu(): Gpu? = readOrNull {
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)) return@readOrNull null
    try {
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val wanted = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
        if (!EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) || count[0] == 0) return@readOrNull null
        val glContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        try {
            if (!EGL14.eglMakeCurrent(display, surface, surface, glContext)) return@readOrNull null
            Gpu(GLES20.glGetString(GLES20.GL_RENDERER), GLES20.glGetString(GLES20.GL_VENDOR), GLES20.glGetString(GLES20.GL_VERSION))
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, glContext)
        }
    } finally {
        EGL14.eglTerminate(display)
    }
}

private fun memoryFacts(context: Context): FactGroup {
    val ram = readMemory(context)
    val storage = readVolume(Environment.getDataDirectory())
    return FactGroup(
        "Memory",
        listOf(
            "Total RAM" to ram?.total?.let(::formatByteSize),
            "Used RAM" to ram?.let { "${formatByteSize(it.used)} (${it.usedPercent}%)" },
            "Available RAM" to ram?.available?.let(::formatByteSize),
            "Total storage" to storage?.total?.let(::formatByteSize),
            "Used storage" to storage?.let { "${formatByteSize(it.used)} (${it.usedPercent}%)" },
            "Free storage" to storage?.free?.let(::formatByteSize),
        ),
    )
}

/** Room in RAM or on a disk, in bytes. */
data class Space(val total: Long, val available: Long, val lowBelow: Long? = null) {
    val used: Long get() = (total - available).coerceAtLeast(0)
    val free: Long get() = available
    val usedPercent: Int get() = if (total <= 0) 0 else (used * 100.0 / total).toInt().coerceIn(0, 100)
}

fun readMemory(context: Context): Space? {
    val info = ActivityManager.MemoryInfo()
    readOrNull { (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(info) }
    return if (info.totalMem <= 0) null else Space(info.totalMem, info.availMem, info.threshold)
}

fun readVolume(folder: File): Space? = readOrNull { StatFs(folder.path).let { Space(it.totalBytes, it.availableBytes) } }?.takeIf { it.total > 0 }

private fun screenFacts(context: Context): FactGroup {
    val screen = readDisplay(context)
    return FactGroup(
        "Screen",
        listOf(
            "Resolution" to "${screen.heightPx} × ${screen.widthPx} px",
            "Size" to screen.diagonalInches?.let { "${decimalText(it)} inches" },
            "Density" to "${screen.densityDpi} dpi (${screen.densityName})",
            "Exact density" to "${decimalText(screen.xDpi.toDouble())} × ${decimalText(screen.yDpi.toDouble())} dpi",
            "Refresh rate" to screen.refreshRate?.let(::refreshRateText),
        ),
    )
}

private fun batteryFacts(context: Context): FactGroup {
    val battery = readBattery(context)
    return FactGroup(
        "Battery",
        listOf(
            "Level" to battery.percent?.let { "$it%" },
            "Status" to battery.state.takeIf { it != BatteryState.UNKNOWN }?.label,
            "Health" to battery.health,
            "Power source" to battery.source,
            "Temperature" to battery.celsius?.let { "${decimalText(it)} °C" },
            "Voltage" to battery.millivolts?.let { "$it mV" },
            "Current" to battery.milliamps?.let { "$it mA" },
            "Power" to battery.watts?.let { "${decimalText(it, 2)} W" },
            "Charge left" to battery.chargeLeftMah?.let { "$it mAh" },
            "Time to full" to battery.millisToFull?.let(::durationText),
            "Charge cycles" to battery.cycles?.toString(),
        ),
    )
}

@SuppressLint("MissingPermission")
private fun connectivityFacts(context: Context): FactGroup {
    val features = context.packageManager
    val bluetooth = readOrNull { (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter }
    val nfc = readOrNull { (context.getSystemService(Context.NFC_SERVICE) as? NfcManager)?.defaultAdapter }
    val isOreo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    val hasNfc = features.hasSystemFeature(PackageManager.FEATURE_NFC)
    return FactGroup(
        "Connectivity",
        listOf(
            "Bluetooth" to yesNo(features.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)),
            "Bluetooth LE" to yesNo(features.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)),
            "Multiple advertisement" to yesNo(readOrNull { bluetooth?.isMultipleAdvertisementSupported }),
            "Offloaded filtering" to yesNo(readOrNull { bluetooth?.isOffloadedFilteringSupported }),
            "Offloaded scan batching" to yesNo(readOrNull { bluetooth?.isOffloadedScanBatchingSupported }),
            "LE 2M PHY" to if (isOreo) yesNo(readOrNull { bluetooth?.isLe2MPhySupported }) else null,
            "LE Coded PHY" to if (isOreo) yesNo(readOrNull { bluetooth?.isLeCodedPhySupported }) else null,
            "LE extended advertising" to if (isOreo) yesNo(readOrNull { bluetooth?.isLeExtendedAdvertisingSupported }) else null,
            "LE periodic advertising" to if (isOreo) yesNo(readOrNull { bluetooth?.isLePeriodicAdvertisingSupported }) else null,
            "LE Audio" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) yesNo(readOrNull { bluetooth?.isLeAudioSupported() }?.let { it == BluetoothStatusCodes.FEATURE_SUPPORTED }) else null,
            "NFC" to yesNo(hasNfc),
            "Secure NFC" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasNfc) yesNo(readOrNull { nfc?.isSecureNfcSupported }) else null,
            "Ultra-wideband" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) yesNo(features.hasSystemFeature(PackageManager.FEATURE_UWB)) else null,
            "USB host" to yesNo(features.hasSystemFeature(PackageManager.FEATURE_USB_HOST)),
            "USB accessory" to yesNo(features.hasSystemFeature(PackageManager.FEATURE_USB_ACCESSORY)),
            "USB debugging" to readOrNull { Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1 }?.let { if (it) "On" else "Off" },
        ),
    )
}

private fun systemFacts(context: Context): FactGroup {
    val features = context.packageManager
    val vulkan = readOrNull { features.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }?.version }
    val playServices = readOrNull { features.getPackageInfo("com.google.android.gms", 0).versionName }
    return FactGroup(
        "System",
        listOf(
            "Android version" to Build.VERSION.RELEASE,
            "API level" to Build.VERSION.SDK_INT.toString(),
            "Release type" to if (Build.VERSION.CODENAME == "REL") "Final" else "Preview ${Build.VERSION.CODENAME}",
            "Security patch" to known(Build.VERSION.SECURITY_PATCH),
            "MIUI version" to systemProperty("ro.miui.ui.version.name"),
            "Build number" to known(Build.DISPLAY),
            "Base build" to known(Build.VERSION.BASE_OS),
            "Bootloader" to known(Build.BOOTLOADER),
            "Baseband" to known(readOrNull { Build.getRadioVersion() }),
            "Kernel" to System.getProperty("os.version"),
            "Java VM" to System.getProperty("java.vm.name")?.let { name -> listOfNotNull(name, System.getProperty("java.vm.version")).joinToString(" ") },
            "Language" to Locale.getDefault().displayLanguage,
            "Time zone" to TimeZone.getDefault().id,
            "Google Play services" to (playServices ?: "Not installed"),
            "OpenGL ES" to readOrNull { (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.deviceConfigurationInfo?.glEsVersion },
            "Vulkan" to (vulkan?.takeIf { it > 0 }?.let(::vulkanVersion) ?: "Not supported"),
            "Project Treble" to yesNo(systemFlag("ro.treble.enabled")),
            "Seamless updates" to yesNo(systemFlag("ro.build.ab_update")),
            "Dynamic partitions" to yesNo(systemFlag("ro.boot.dynamic_partitions")),
            "Running for" to durationText(SystemClock.elapsedRealtime()),
        ),
    )
}

internal fun vulkanVersion(packed: Int): String = "${packed shr 22 and 0x7F}.${packed shr 12 and 0x3FF}.${packed and 0xFFF}"

/** There is no public way to ask for these, and some phones refuse this one too. */
@SuppressLint("PrivateApi")
private fun systemProperty(name: String): String? = readOrNull {
    Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, name) as? String
}?.takeIf { it.isNotBlank() }

private fun systemFlag(name: String): Boolean = systemProperty(name) in listOf("true", "1", "yes", "on", "y")
