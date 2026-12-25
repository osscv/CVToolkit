package cv.toolkit.device

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The phone's main screen. Width is always the short side. */
data class DisplayReading(
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val xDpi: Float,
    val yDpi: Float,
    val refreshRate: Float?,
    val refreshRates: List<Float>,
    /** Null when the phone doesn't say, empty without HDR. */
    val hdrTypes: List<String>?,
    val isWideColor: Boolean?,
) {
    val density: Float get() = densityDpi / 160f
    val densityName: String get() = densityName(densityDpi)
    val diagonalInches: Double? get() = if (xDpi <= 0 || yDpi <= 0) null else hypot(widthPx / xDpi.toDouble(), heightPx / yDpi.toDouble())
    val pixelsPerInch: Double? get() = diagonalInches?.takeIf { it > 0 }?.let { hypot(widthPx.toDouble(), heightPx.toDouble()) / it }
}

@Suppress("DEPRECATION")
fun readDisplay(context: Context): DisplayReading {
    // Unlike the window's size, the display's stays right in split screen and on a page without a window.
    val display = readOrNull { (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.getDisplay(Display.DEFAULT_DISPLAY) }
    val metrics = DisplayMetrics().also { it.setTo(context.resources.displayMetrics) }
    readOrNull { display?.getRealMetrics(metrics) }
    val hdr = readOrNull {
        when {
            display == null -> null
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> display.mode.supportedHdrTypes
            else -> display.hdrCapabilities?.supportedHdrTypes
        }
    }
    val isTurned = metrics.widthPixels > metrics.heightPixels
    return DisplayReading(
        widthPx = min(metrics.widthPixels, metrics.heightPixels),
        heightPx = max(metrics.widthPixels, metrics.heightPixels),
        densityDpi = metrics.densityDpi,
        xDpi = if (isTurned) metrics.ydpi else metrics.xdpi,
        yDpi = if (isTurned) metrics.xdpi else metrics.ydpi,
        refreshRate = readOrNull { display?.refreshRate }?.takeIf { it > 0 },
        refreshRates = readOrNull { display?.supportedModes?.map { it.refreshRate } }.orEmpty().distinctBy(::refreshRateText).sorted(),
        hdrTypes = hdr?.toList()?.mapNotNull(::hdrName)?.distinct(),
        isWideColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) readOrNull { display?.isWideColorGamut } else null,
    )
}

private fun hdrName(type: Int): String? = when (type) {
    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
    Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
    Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
    else -> null
}

/** 59.94 Hz is a real rate of its own, 60.000004 Hz is not. */
fun refreshRateText(hertz: Float): String = "${decimalText(hertz.toDouble(), 2)}\u00A0Hz"

internal fun densityName(dpi: Int): String = when {
    dpi <= DisplayMetrics.DENSITY_LOW -> "ldpi"
    dpi <= DisplayMetrics.DENSITY_MEDIUM -> "mdpi"
    dpi <= DisplayMetrics.DENSITY_HIGH -> "hdpi"
    dpi <= DisplayMetrics.DENSITY_XHIGH -> "xhdpi"
    dpi <= DisplayMetrics.DENSITY_XXHIGH -> "xxhdpi"
    else -> "xxxhdpi"
}

/** The shape as makers write it, "20:9" or "19.5:9". Exact fractions of odd sizes say nothing. */
internal fun aspectRatio(longSide: Int, shortSide: Int): String {
    if (longSide <= 0 || shortSide <= 0) return "–"
    val ratio = longSide.toDouble() / shortSide
    val plain = listOf(4 to 3, 3 to 2, 16 to 10, 5 to 3).firstOrNull { (a, b) -> abs(ratio - a.toDouble() / b) < 0.01 }
    return if (plain != null) "${plain.first}:${plain.second}" else "${decimalText(Math.round(ratio * 9 * 2) / 2.0)}:9"
}
