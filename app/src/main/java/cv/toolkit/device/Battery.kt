package cv.toolkit.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import kotlin.math.abs

enum class BatteryState(val label: String) {
    CHARGING("Charging"),
    DISCHARGING("On battery"),
    FULL("Full"),
    NOT_CHARGING("Plugged in, not charging"),
    UNKNOWN("Unknown"),
}

/** One look at the battery. What the phone doesn't report is null. */
data class BatteryReading(
    val percent: Int?,
    val state: BatteryState,
    val health: String?,
    val isHealthy: Boolean?,
    val source: String?,
    val celsius: Double?,
    val millivolts: Int?,
    /** Without direction: phones disagree on whether charging is plus or minus. */
    val milliamps: Int?,
    val averageMilliamps: Int?,
    val technology: String?,
    val chargeLeftMah: Int?,
    val energyMilliwattHours: Double?,
    val cycles: Int?,
    val chargeType: String?,
    val millisToFull: Long?,
    val millisToEmpty: Long?,
) {
    val watts: Double? get() = if (milliamps == null || millivolts == null) null else milliamps * millivolts.toDouble() / 1_000_000

    /** What the battery would hold when full, from the charge in it now. Too rough at a low level. */
    val fullChargeMah: Int? get() = if (chargeLeftMah == null || percent == null || percent < 20) null else (chargeLeftMah * 100L / percent).toInt()
}

private const val CYCLE_COUNT = "android.os.extra.CYCLE_COUNT"

fun readBattery(context: Context): BatteryReading {
    val status = readOrNull { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    fun extra(name: String): Int? = status?.getIntExtra(name, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }
    fun property(id: Int): Int? = readOrNull { manager?.getIntProperty(id) }

    val state = when (extra(BatteryManager.EXTRA_STATUS)) {
        BatteryManager.BATTERY_STATUS_CHARGING -> BatteryState.CHARGING
        BatteryManager.BATTERY_STATUS_DISCHARGING -> BatteryState.DISCHARGING
        BatteryManager.BATTERY_STATUS_FULL -> BatteryState.FULL
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> BatteryState.NOT_CHARGING
        else -> BatteryState.UNKNOWN
    }
    val health = extra(BatteryManager.EXTRA_HEALTH)
    val isBusy = state == BatteryState.CHARGING || state == BatteryState.DISCHARGING
    return BatteryReading(
        percent = batteryPercent(extra(BatteryManager.EXTRA_LEVEL), extra(BatteryManager.EXTRA_SCALE)),
        state = state,
        health = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Too hot"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Worn out"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Voltage too high"
            BatteryManager.BATTERY_HEALTH_COLD -> "Too cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Faulty"
            else -> null
        },
        isHealthy = when (health) {
            null, BatteryManager.BATTERY_HEALTH_UNKNOWN -> null
            else -> health == BatteryManager.BATTERY_HEALTH_GOOD
        },
        source = when (extra(BatteryManager.EXTRA_PLUGGED)) {
            0 -> "Battery"
            BatteryManager.BATTERY_PLUGGED_AC -> "Charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless charger"
            BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
            else -> null
        },
        celsius = extra(BatteryManager.EXTRA_TEMPERATURE)?.let { it / 10.0 },
        millivolts = extra(BatteryManager.EXTRA_VOLTAGE)?.let(::toMillivolts),
        milliamps = property(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)?.let { toMilliamps(it, isBusy) },
        averageMilliamps = property(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)?.let { toMilliamps(it, isBusy) },
        technology = status?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() && it != "Unknown" },
        chargeLeftMah = property(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.let(::toMilliampHours),
        energyMilliwattHours = readOrNull { manager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER) }?.takeIf { it > 0 }?.let { it / 1_000_000.0 },
        cycles = (extra(CYCLE_COUNT) ?: kernelValue("/sys/class/power_supply/battery/cycle_count")?.toIntOrNull())?.takeIf { it > 0 },
        chargeType = kernelValue("/sys/class/power_supply/battery/charge_type"),
        millisToFull = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && state == BatteryState.CHARGING) {
            readOrNull { manager?.computeChargeTimeRemaining() }?.takeIf { it > 0 }
        } else {
            null
        },
        millisToEmpty = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && state == BatteryState.DISCHARGING) {
            readOrNull { (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.batteryDischargePrediction?.toMillis() }?.takeIf { it > 0 }
        } else {
            null
        },
    )
}

internal fun batteryPercent(level: Int?, scale: Int?): Int? =
    if (level == null || scale == null || level < 0 || scale <= 0) null else (level * 100 / scale).coerceIn(0, 100)

/** Android asks for millivolts; a few phones give whole volts. */
internal fun toMillivolts(raw: Int): Int? = when {
    raw <= 0 -> null
    raw < 100 -> raw * 1000
    else -> raw
}

/**
 * Android asks for microamperes, but some phones give milliamperes. With the screen on a phone
 * never moves less than 10 mA while it charges or runs on its battery, so smaller numbers are that.
 */
internal fun toMilliamps(raw: Int, isBusy: Boolean): Int? = when {
    raw == Int.MIN_VALUE || raw == Int.MAX_VALUE -> null
    raw == 0 -> if (isBusy) null else 0
    isBusy && abs(raw) < 10_000 -> abs(raw)
    else -> abs(raw) / 1000
}

/** The same mix-up for the charge left: no phone runs on 20 mAh. */
internal fun toMilliampHours(raw: Int): Int? = when {
    raw <= 0 -> null
    raw < 20_000 -> raw
    else -> raw / 1000
}
